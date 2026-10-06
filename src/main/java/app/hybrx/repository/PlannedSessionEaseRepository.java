package app.hybrx.repository;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Com'era una seduta alleggerita prima del primo alleggerimento, e com'è dopo (V146, 06/10): da qui si contano il 20%
 * in meno e la metà, così che una seduta già alleggerita non si alleggerisca una seconda volta - un dolore che scende e
 * risale, i DOMS proposti due volte (Luca: «Con la tabella»).
 *
 * <p>La riga è della seduta e non ha un {@code user_id}: ogni istruzione unisce {@code planned_sessions} e filtra
 * sull'atleta, e la riga se ne va con la seduta per cascata. Con JDBC e non un'entità, come i dolori: una riga che si
 * scrive con un {@code INSERT ... ON CONFLICT} e si cancella.
 */
@Repository
public class PlannedSessionEaseRepository {

    /** Com'era la seduta prima del primo alleggerimento, e com'è dopo l'ultimo. */
    public record Ease(BigDecimal kmBefore, Short minBefore, BigDecimal kmAfter, Short minAfter) {

        /**
         * Vale finché la seduta è ancora com'era dopo: cambiata a mano dall'atleta, quella è la sua seduta nuova, e il
         * «prima» non conta più.
         */
        public boolean holdsFor(BigDecimal km, Short min) {
            return sameKm(kmAfter, km) && Objects.equals(minAfter, min);
        }
    }

    /** Due km uguali anche con scale diverse: 8 e 8.0. */
    public static boolean sameKm(BigDecimal a, BigDecimal b) {
        return a == null || b == null ? a == b : a.compareTo(b) == 0;
    }

    private final JdbcTemplate jdbc;

    public PlannedSessionEaseRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Le righe di queste sedute dell'atleta, per seduta; una seduta mai alleggerita non c'è. */
    public Map<UUID, Ease> of(UUID userId, Collection<UUID> sessionIds) {
        Map<UUID, Ease> found = new HashMap<>();
        if (sessionIds == null || sessionIds.isEmpty()) {
            return found;
        }
        String marks = String.join(", ", java.util.Collections.nCopies(sessionIds.size(), "?"));
        Object[] arguments = new Object[sessionIds.size() + 1];
        arguments[0] = userId;
        int at = 1;
        for (UUID id : sessionIds) {
            arguments[at++] = id;
        }
        jdbc.query("""
                SELECT e.session_id, e.km_before, e.min_before, e.km_after, e.min_after
                FROM planned_session_eases e JOIN planned_sessions s ON s.id = e.session_id
                WHERE s.user_id = ? AND e.session_id IN (%s)
                """.formatted(marks), rs -> {
            found.put(rs.getObject(1, UUID.class), new Ease(rs.getBigDecimal(2), shortOrNull(rs, 3),
                    rs.getBigDecimal(4), shortOrNull(rs, 5)));
        }, arguments);
        return found;
    }

    /**
     * Scrive com'era prima e com'è dopo. Il «prima» lo decide chi chiama: quello di una riga che vale ancora, o la seduta
     * com'era un attimo fa se è la prima volta. Una seduta che non è dell'atleta non scrive niente.
     */
    public void remember(UUID userId, UUID sessionId, BigDecimal kmBefore, Short minBefore, BigDecimal kmAfter,
            Short minAfter) {
        jdbc.update("""
                INSERT INTO planned_session_eases (session_id, km_before, min_before, km_after, min_after)
                SELECT s.id, ?, ?, ?, ?
                FROM planned_sessions s WHERE s.id = ? AND s.user_id = ?
                ON CONFLICT (session_id) DO UPDATE SET km_before = EXCLUDED.km_before,
                    min_before = EXCLUDED.min_before, km_after = EXCLUDED.km_after, min_after = EXCLUDED.min_after
                """, kmBefore, minBefore, kmAfter, minAfter, sessionId, userId);
    }

    /** La seduta è tornata com'era prima («annulla»): la riga se ne va. */
    public void forget(UUID userId, UUID sessionId) {
        jdbc.update("""
                DELETE FROM planned_session_eases e USING planned_sessions s
                WHERE e.session_id = s.id AND s.id = ? AND s.user_id = ?
                """, sessionId, userId);
    }

    private static Short shortOrNull(java.sql.ResultSet rs, int column) throws java.sql.SQLException {
        short value = rs.getShort(column);
        return rs.wasNull() ? null : value;
    }
}
