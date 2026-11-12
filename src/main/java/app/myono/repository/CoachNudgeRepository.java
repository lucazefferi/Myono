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

    /** Una fetta delle righe scritte prima di {@code before}, per il lavoro notturno. */
    public int deleteOlderThan(Instant before, int limit) {
        return jdbc.update("""
                DELETE FROM coach_nudges WHERE ctid IN (SELECT ctid FROM coach_nudges WHERE created_at < ? LIMIT ?)
                """, Timestamp.from(before), limit);
    }
}
