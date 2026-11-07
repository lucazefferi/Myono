package app.hybrx.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Quello che l'atleta ha accettato entrando (07/11, V214): una riga per card e per versione del suo testo in
 * {@code agreements}, e il momento e la versione del percorso intero in {@code users}. L'atleta è in ogni query.
 */
@Repository
public class AgreementRepository {

    /** L'ultima versione accettata di una card, e quando. */
    public record Accepted(int version, Instant at) {
    }

    private final JdbcTemplate jdbc;

    public AgreementRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Per ogni card accettata, la versione più alta e il momento in cui è stata accettata. Una query. */
    public Map<String, Accepted> accepted(UUID userId) {
        Map<String, Accepted> accepted = new HashMap<>();
        jdbc.query("""
                SELECT DISTINCT ON (kind) kind, version, accepted_at FROM agreements
                 WHERE user_id = ? ORDER BY kind, version DESC
                """, rs -> {
            accepted.put(rs.getString("kind"), new Accepted(rs.getInt("version"),
                    rs.getTimestamp("accepted_at").toInstant()));
        }, userId);
        return accepted;
    }

    /**
     * Segna una card accettata in questa versione, una volta: due tocchi insieme scrivono una riga (ON CONFLICT), e chi la
     * riaccetta non sposta il momento della prima volta.
     */
    public void accept(UUID userId, String kind, int version, Instant at) {
        jdbc.update("""
                INSERT INTO agreements (user_id, kind, version, accepted_at) VALUES (?, ?, ?, ?)
                ON CONFLICT (user_id, kind, version) DO NOTHING
                """, userId, kind, (short) version, Timestamp.from(at));
    }

    /**
     * Il percorso intero accettato: il momento della prima volta resta, la versione si aggiorna a quella di adesso.
     */
    public void finish(UUID userId, String version, Instant at) {
        jdbc.update("""
                UPDATE users SET tester_terms_accepted_at = COALESCE(tester_terms_accepted_at, ?), tester_terms_version = ?
                 WHERE id = ?
                """, Timestamp.from(at), version, userId);
    }

    /** Quando il percorso è stato accettato tutto, o vuoto. */
    public Optional<Instant> finishedAt(UUID userId) {
        return jdbc.query("SELECT tester_terms_accepted_at FROM users WHERE id = ? AND tester_terms_accepted_at IS NOT NULL",
                (rs, row) -> rs.getTimestamp(1).toInstant(), userId).stream().findFirst();
    }
}
