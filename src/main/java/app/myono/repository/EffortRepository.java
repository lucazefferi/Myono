package app.myono.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * «Quanto hai spinto?» (07/11, V213): lo sforzo da 1 a 10 che l'atleta dice di un allenamento, sulla sua riga di
 * {@code activities}; e quello che la condizione legge degli ultimi allenamenti per stimarne il costo
 * ({@code WorkoutCosts}). L'atleta è in ogni query.
 *
 * <p>Un {@code UPDATE} suo, e non un campo dell'entità: {@code Activity} non ha {@code @DynamicUpdate}, e un salvataggio
 * dell'allenamento che riscrive la riga intera rimetterebbe lo sforzo com'era quando l'aveva letta (la spunta persa del
 * 26/09, {@code src/main/java/CLAUDE.md}). Questa colonna la scrive un gesto solo.
 */
@Repository
public class EffortRepository {

    /** Un allenamento che aspetta lo sforzo: la riga, il suo titolo o lo sport, e quando è cominciato. */
    public record Waiting(UUID activityId, String title, String sportType, Instant startTime) {
    }

    /**
     * Un allenamento recente come lo legge la condizione: quando, quanto, che sport, il carico del cardiofrequenzimetro e lo
     * sforzo detto se ci sono, e la seduta di palestra dietro, se c'è. With laps, the time and distance of its work laps
     * (within {@code WorkoutCosts.WORK_LAP_SHARE} of the fastest), so intervals are read at their work pace.
     */
    public record Recent(UUID activityId, Instant start, int seconds, String sportType, Double trimp, Integer effort,
            Double distanceMeters, UUID session, String title, String source, Double workSeconds, Double workMeters) {

        /** Senza il titolo né la fonte: la forma di prima del 14/11, quando il nome di uno sport «Altro» non si leggeva. */
        public Recent(UUID activityId, Instant start, int seconds, String sportType, Double trimp, Integer effort,
                Double distanceMeters, UUID session) {
            this(activityId, start, seconds, sportType, trimp, effort, distanceMeters, session, null, null);
        }

        /** Without the work laps: a workout with no laps, or one built by hand in a test. */
        public Recent(UUID activityId, Instant start, int seconds, String sportType, Double trimp, Integer effort,
                Double distanceMeters, UUID session, String title, String source) {
            this(activityId, start, seconds, sportType, trimp, effort, distanceMeters, session, title, source, null, null);
        }

        /** Quando è finito: l'inizio più la durata. */
        public Instant end() {
            return start.plusSeconds(Math.max(0, seconds));
        }
    }

    /** Una serie spuntata di una seduta di palestra: l'esercizio, il carico, le ripetizioni come scritte, il riposo. */
    public record DoneSet(UUID session, String exercise, java.math.BigDecimal kg, String reps, Integer restSeconds) {
    }

    private final JdbcTemplate jdbc;

    public EffortRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Segna lo sforzo di un allenamento dell'atleta.
     *
     * @return se la riga c'era, ed era sua
     */
    public boolean rate(UUID userId, UUID activityId, int effort) {
        return jdbc.update("""
                UPDATE activities SET effort = ?, effort_at = now() WHERE id = ? AND user_id = ?
                """, (short) effort, activityId, userId) == 1;
    }

    /** Un allenamento dell'atleta cominciato da {@code since} e ancora senza sforzo, o vuoto. */
    public Optional<Waiting> unrated(UUID userId, UUID activityId, Instant since) {
        return jdbc.query("""
                SELECT id, title, sport_type, start_time FROM activities
                 WHERE id = ? AND user_id = ? AND start_time >= ? AND effort IS NULL
                """, EffortRepository::waitingOf, activityId, userId, Timestamp.from(since)).stream().findFirst();
    }

    /**
     * L'allenamento più recente cominciato da {@code since} che non ha ancora lo sforzo, fra quelli che non sono in
     * {@code later} (i «Dopo» di questa visita). Uno solo: la carta chiede di uno alla volta, l'ultimo.
     */
    public Optional<Waiting> waiting(UUID userId, Instant since, java.util.Collection<UUID> later) {
        // Qualche riga e il filtro in Java: i «Dopo» di una visita sono uno o due, e un array di UUID come parametro il
        // driver non lo sa inferire.
        return jdbc.query("""
                SELECT id, title, sport_type, start_time FROM activities
                 WHERE user_id = ? AND start_time >= ? AND start_time <= now() AND effort IS NULL
                 ORDER BY start_time DESC, id DESC LIMIT ?
                """, EffortRepository::waitingOf, userId, Timestamp.from(since), (later == null ? 0 : later.size()) + 1)
                .stream().filter(one -> later == null || !later.contains(one.activityId())).findFirst();
    }

    private static Waiting waitingOf(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        return new Waiting(rs.getObject("id", UUID.class), rs.getString("title"), rs.getString("sport_type"),
                rs.getTimestamp("start_time").toInstant());
    }

    /**
     * Gli allenamenti cominciati da {@code since}, dal più vecchio: una query, sull'indice per atleta e inizio. Al più
     * cinquanta, una difesa contro un importatore impazzito e non la finestra.
     */
    public java.util.List<Recent> recentSince(UUID userId, Instant since) {
        return recentSince(userId, since, 50);
    }

    /** The same with room for months: {@code most} is the defence. */
    public java.util.List<Recent> recentSince(UUID userId, Instant since, int most) {
        return jdbc.query("""
                SELECT a.id, a.start_time, """ + " " + app.myono.model.ActivityTime.SQL_A + " " + """
                 AS seconds, a.sport_type, a.training_load, a.effort, a.distance_m, a.title, a.source,
                       """ + " " + ActivitySourceRepository.SESSION_BEHIND_A + " " + """
                        AS session, w.work_s, w.work_m
                  FROM activities a
                  LEFT JOIN LATERAL (
                       SELECT sum(l.elapsed_s) AS work_s, sum(l.distance_m) AS work_m
                         FROM activity_laps l
                        WHERE l.activity_id = a.id AND l.user_id = a.user_id AND l.distance_m >= 200
                          AND l.elapsed_s / NULLIF(l.distance_m, 0) <= ? * (
                              SELECT min(f.elapsed_s / NULLIF(f.distance_m, 0)) FROM activity_laps f
                               WHERE f.activity_id = a.id AND f.user_id = a.user_id AND f.distance_m >= 200)
                  ) w ON true
                 WHERE a.user_id = ? AND a.start_time >= ? AND a.start_time <= now()
                 ORDER BY a.start_time, a.id
                 LIMIT ?
                """,
                (rs, row) -> new Recent(rs.getObject("id", UUID.class), rs.getTimestamp("start_time").toInstant(),
                        rs.getInt("seconds"), rs.getString("sport_type"), decimal(rs, "training_load"),
                        (Integer) rs.getObject("effort", Integer.class), decimal(rs, "distance_m"),
                        ActivitySourceRepository.asSessionId(rs.getString("session")).orElse(null),
                        rs.getString("title"), rs.getString("source"), decimal(rs, "work_s"), decimal(rs, "work_m")),
                app.myono.service.WorkoutCosts.WORK_LAP_SHARE, userId, Timestamp.from(since), most);
    }

    /**
     * Le serie spuntate di queste sedute di palestra dell'atleta, con un carico: una query per tutte. Gli esercizi
     * sostituiti o alleggeriti contano come gli altri: qui si chiede quanto è stata dura la seduta, non la scheda.
     */
    public java.util.List<DoneSet> doneSets(UUID userId, java.util.Collection<UUID> sessions) {
        if (sessions.isEmpty()) {
            return java.util.List.of();
        }
        return jdbc.query("""
                SELECT e.session_id, e.exercise_name, s.weight_kg, s.reps, s.rest_seconds
                  FROM workout_set_logs s
                  JOIN workout_exercise_notes e ON e.id = s.exercise_note_id
                  JOIN workout_sessions w ON w.id = e.session_id
                 WHERE w.user_id = ? AND e.session_id = ANY(CAST(? AS uuid[])) AND s.completed AND NOT e.left_out
                """, (rs, row) -> new DoneSet(rs.getObject("session_id", UUID.class),
                        rs.getString("exercise_name"), rs.getBigDecimal("weight_kg"), rs.getString("reps"),
                        (Integer) rs.getObject("rest_seconds", Integer.class)), userId, SqlArrays.uuids(sessions));
    }

    /** Un {@code NUMERIC} letto come numero, o null: il driver non lo converte in {@code Double} da sé. */
    private static Double decimal(java.sql.ResultSet rs, String column) throws java.sql.SQLException {
        java.math.BigDecimal value = rs.getBigDecimal(column);
        return value == null ? null : value.doubleValue();
    }
}
