package app.myono.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Quello che il coach ha già scritto da solo in chat ({@code coach_nudges}, V206): un motivo e il suo soggetto, una volta.
 * L'atleta è in ogni query.
 */
@Repository
public class CoachNudgeRepository {

    private final JdbcTemplate jdbc;

    public CoachNudgeRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Prende il motivo per questo atleta, se nessuno l'ha già preso: due aperture insieme della home e della chat lo
     * chiedono tutte e due, e lo scrive una sola (ON CONFLICT, la regola di {@code src/main/java/app/myono/repository/CLAUDE.md}).
     *
     * @return se è stato preso adesso, cioè se il messaggio va scritto
     */
    public boolean claim(UUID userId, String kind, String subject) {
        return jdbc.update("""
                INSERT INTO coach_nudges (user_id, kind, subject) VALUES (?, ?, ?)
                ON CONFLICT (user_id, kind, subject) DO NOTHING
                """, userId, kind, subject) == 1;
    }

    /**
     * Lascia il motivo preso, perché il messaggio non è stato scritto (09/11, l'apertura e la chiusura della giornata): il
     * modello non ha risposto o il tetto era pieno, e il giro dopo deve poter riprovare.
     */
    public void release(UUID userId, String kind, String subject) {
        jdbc.update("DELETE FROM coach_nudges WHERE user_id = ? AND kind = ? AND subject = ?", userId, kind, subject);
    }

    /** Se il motivo è già stato preso per questo atleta e questo soggetto. */
    public boolean taken(UUID userId, String kind, String subject) {
        Integer found = jdbc.queryForObject("""
                SELECT count(*) FROM coach_nudges WHERE user_id = ? AND kind = ? AND subject = ?
                """, Integer.class, userId, kind, subject);
        return found != null && found > 0;
    }

    /**
     * Quali di questi soggetti sono già stati presi per questo atleta e questo motivo: una query sola per tutti (16/11, la
     * revisione di «com'è adesso?»: era {@link #taken} per ogni dolore e infortunio dovuto, una query per riga).
     */
    public java.util.Set<String> takenAmong(UUID userId, String kind, java.util.Collection<String> subjects) {
        if (subjects == null || subjects.isEmpty()) {
            return java.util.Set.of();
        }
        return new java.util.HashSet<>(jdbc.queryForList("""
                SELECT subject FROM coach_nudges WHERE user_id = ? AND kind = ? AND subject = ANY(CAST(? AS text[]))
                """, String.class, userId, kind, subjects.toArray(String[]::new)));
    }

    /** Una fetta delle righe scritte prima di {@code before}, per il lavoro notturno. */
    public int deleteOlderThan(Instant before, int limit) {
        return jdbc.update("""
                DELETE FROM coach_nudges WHERE ctid IN (SELECT ctid FROM coach_nudges WHERE created_at < ? LIMIT ?)
                """, Timestamp.from(before), limit);
    }

    /**
     * Un allenamento che aspetta il suo messaggio (01/12, {@code WorkoutCheers}).
     *
     * @param activityId la riga di {@code activities}: una sola anche per un allenamento fatto in app e arrivato anche
     *                   dall'orologio, perché le due si fondono all'entrata ({@code DuplicateWorkoutMerge})
     * @param source     da dove è entrato ({@code IN_APP}, {@code HEALTHKIT}, {@code HEALTH_CONNECT}, ...)
     */
    public record WorkoutDone(UUID activityId, UUID userId, String sportType, String source, Instant startTime) {
    }

    /**
     * Gli allenamenti entrati in Myono fra {@code enteredAfter} e {@code enteredBefore}, cominciati dopo
     * {@code startedAfter}, che non hanno ancora il loro messaggio ({@code kind}, con l'id della riga come soggetto): una query
     * per tutti gli atleti, i più vecchi per primi, al più {@code limit}. L'ora di entrata è {@code created_at}, che ha il suo
     * indice (V269); il messaggio già scritto lo dice l'indice unico di {@code coach_nudges}.
     */
    public java.util.List<WorkoutDone> workoutsWithoutTheirMessage(String kind, Instant enteredAfter, Instant enteredBefore,
            Instant startedAfter, int limit) {
        return jdbc.query(WORKOUTS_WITHOUT_THEIR_MESSAGE, (rs, row) -> new WorkoutDone(rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class), rs.getString("sport_type"), rs.getString("source"),
                rs.getTimestamp("start_time").toInstant()), kind, Timestamp.from(enteredAfter), Timestamp.from(enteredBefore),
                Timestamp.from(startedAfter), limit);
    }

    private static final String WORKOUTS_WITHOUT_THEIR_MESSAGE = """
            SELECT a.id, a.user_id, a.sport_type, a.source, a.start_time
            FROM activities a
            WHERE NOT EXISTS (SELECT 1 FROM coach_nudges n
                              WHERE n.user_id = a.user_id AND n.kind = ? AND n.subject = CAST(a.id AS text))
              AND a.created_at > ? AND a.created_at <= ? AND a.start_time > ?
            ORDER BY a.created_at, a.id
            LIMIT ?
            """;

    /**
     * Quanti allenamenti l'atleta ha cominciato da {@code from} fino a {@code upTo} compreso: il numero di un allenamento nella
     * sua settimana, contato con lui (01/12, {@code WorkoutCheers}). Sull'indice {@code (user_id, start_time)}.
     */
    public int workoutsStartedBetween(UUID userId, Instant from, Instant upTo) {
        Integer count = jdbc.queryForObject("""
                SELECT count(*) FROM activities WHERE user_id = ? AND start_time >= ? AND start_time <= ?
                """, Integer.class, userId, Timestamp.from(from), Timestamp.from(upTo));
        return count == null ? 0 : count;
    }
}
