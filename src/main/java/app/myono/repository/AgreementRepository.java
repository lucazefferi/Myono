package app.myono.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Quello che l'atleta ha accettato entrando (07/11, V214): una riga per card e per versione del suo testo in
 * {@code agreements}, con chi l'ha accettata - l'email dell'account, e sull'NDA nome, cognome e data di nascita - e il
 * momento e la versione del percorso intero in {@code users}. L'atleta è in ogni query.
 *
 * <p>Le righe restano quando l'account se ne va ({@code ON DELETE SET NULL}, Luca: «devono rimanere anche a noi disponibili
 * per tutelarci»), con l'email e il nome copiati: sono la prova dell'accordo. Le toglie {@link #deleteOrphansAcceptedBefore},
 * dieci anni dopo.
 */
@Repository
public class AgreementRepository {

    /** L'ultima versione accettata di una card, e quando. */
    public record Accepted(int version, Instant at) {
    }

    /** Chi ha accettato l'NDA, come l'ha scritto. */
    public record Identity(String firstName, String lastName, LocalDate birthDate) {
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
     * riaccetta non sposta il momento della prima volta. L'email si copia dall'account, perché resti quando l'account se ne
     * va; il nome e la data di nascita ci sono sull'NDA, null sulle altre card.
     */
    public void accept(UUID userId, String kind, int version, Instant at, Identity identity) {
        jdbc.update("""
                INSERT INTO agreements (user_id, email, first_name, last_name, birth_date, kind, version, accepted_at)
                SELECT u.id, u.email, ?, ?, ?, ?, ?, ? FROM users u WHERE u.id = ?
                ON CONFLICT (user_id, kind, version) WHERE user_id IS NOT NULL DO NOTHING
                """, identity == null ? null : identity.firstName(), identity == null ? null : identity.lastName(),
                identity == null || identity.birthDate() == null ? null : java.sql.Date.valueOf(identity.birthDate()),
                kind, (short) version, Timestamp.from(at), userId);
    }

    /** Chi ha accettato l'NDA più recente di questo atleta, come l'ha scritto; vuoto se non l'ha accettato. */
    public Optional<Identity> identity(UUID userId) {
        return jdbc.query("""
                SELECT first_name, last_name, birth_date FROM agreements
                 WHERE user_id = ? AND kind = 'NDA' ORDER BY version DESC LIMIT 1
                """, (rs, row) -> new Identity(rs.getString("first_name"), rs.getString("last_name"),
                        rs.getDate("birth_date").toLocalDate()), userId).stream().findFirst();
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

    /** Una fetta delle righe di account che non ci sono più, accettate prima di {@code before}: per la pulizia notturna. */
    public int deleteOrphansAcceptedBefore(Instant before, int limit) {
        return jdbc.update("""
                DELETE FROM agreements WHERE id IN (
                    SELECT id FROM agreements WHERE user_id IS NULL AND accepted_at < ? LIMIT ?)
                """, Timestamp.from(before), limit);
    }
}
