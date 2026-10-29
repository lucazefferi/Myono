package app.hybrx.repository;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import app.hybrx.model.MorningCheckState;

/**
 * Il controllo del mattino di un giorno ({@code week_adaptations}, V183): cosa è stato proposto, il perché, e com'è finita.
 * L'atleta è in ogni query.
 */
@Repository
public class MorningCheckRepository {

    /** La riga di un giorno. */
    public record Stored(String fingerprint, String why, MorningCheckState state) {
    }

    private final JdbcTemplate jdbc;

    public MorningCheckRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Stored> of(UUID userId, LocalDate day) {
        return jdbc.query("SELECT fingerprint, why, state FROM week_adaptations WHERE user_id = ? AND day = ?",
                (rs, n) -> new Stored(rs.getString(1), rs.getString(2), MorningCheckState.valueOf(rs.getString(3))),
                userId, java.sql.Date.valueOf(day)).stream().findFirst();
    }

    /**
     * Una proposta nuova per il giorno, o quella di prima sostituita: due aperture insieme della home la scrivono tutte e
     * due, e la seconda vince senza un errore (ON CONFLICT).
     */
    public void propose(UUID userId, LocalDate day, String fingerprint, String why) {
        jdbc.update("""
                INSERT INTO week_adaptations (user_id, day, fingerprint, why, state) VALUES (?, ?, ?, ?, 'PROPOSED')
                ON CONFLICT (user_id, day) DO UPDATE SET fingerprint = EXCLUDED.fingerprint, why = EXCLUDED.why,
                       state = 'PROPOSED'
                """, userId, java.sql.Date.valueOf(day), fingerprint, why);
    }

    /**
     * Com'è finita, solo se la proposta è ancora quella vista: «Approva» su una giornata che nel frattempo è cambiata non
     * scrive niente.
     *
     * @return se la riga è cambiata
     */
    public boolean close(UUID userId, LocalDate day, String fingerprint, MorningCheckState state) {
        return jdbc.update("""
                UPDATE week_adaptations SET state = ? WHERE user_id = ? AND day = ? AND fingerprint = ?
                   AND state = 'PROPOSED'
                """, state.name(), userId, java.sql.Date.valueOf(day), fingerprint) == 1;
    }

    /** Una fetta delle righe più vecchie di {@code before}, per il lavoro notturno. */
    public int deleteOlderThan(LocalDate before, int limit) {
        return jdbc.update("""
                DELETE FROM week_adaptations WHERE ctid IN (SELECT ctid FROM week_adaptations WHERE day < ? LIMIT ?)
                """, java.sql.Date.valueOf(before), limit);
    }
}
