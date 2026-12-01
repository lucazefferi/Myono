package app.myono.repository;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import app.myono.model.BodyArea;

/**
 * Com'era una seduta alleggerita prima del primo alleggerimento, e com'è dopo (V146, 06/10): da qui si contano il 20%
 * in meno e la metà, così che una seduta già alleggerita non si alleggerisca una seconda volta - un dolore che scende e
 * risale, i DOMS proposti due volte (Luca: «Con la tabella»).
 *
 * <p>La riga è della seduta e non ha un {@code user_id}: ogni istruzione unisce {@code planned_sessions} e filtra
 * sull'atleta, e la riga se ne va con la seduta per cascata. Con JDBC e non un'entità, come i dolori: una riga che si
 * scrive con un {@code INSERT ... ON CONFLICT} e si cancella.
 *
 * <p>Dal 03/11 (V194) la riga dice anche <b>per quale dolore</b> la seduta è stata alleggerita ({@link ForPain}), o
 * niente quando non viene da un dolore: passato, o sceso a 1 o 2, le sue sedute tornano com'erano
 * ({@link #easedFor}).
 *
 * <p>E dal 03/11 (V196) le sedute <b>tolte</b> per un dolore («Toglile»), in una tabella loro perché una seduta tolta non ha
 * km da ricordare e una palestra nemmeno i minuti: quando il dolore passa tornano in programma ({@link #droppedFor}).
 */
@Repository
public class PlannedSessionEaseRepository {

    /**
     * Il dolore che ha alleggerito una seduta (V194): la zona e il lato, che sono la chiave di {@code pain_reports}. Non
     * l'id della riga: «passato» la cancella, e un dolore che torna ne scrive una nuova.
     */
    public record ForPain(BodyArea area, BodyArea.Side side) {
    }

    /**
     * Com'era la seduta prima del primo alleggerimento, e com'è dopo l'ultimo; e il dolore che l'ha alleggerita, o null
     * (i DOMS, una riorganizzazione chiesta al coach); e quando è stato fatto l'ultimo, o null dove non si è letto: un dolore
     * rivalutato dopo lo decide di nuovo (revisione del 01/12, {@code WeekAdaptation}).
     */
    public record Ease(BigDecimal kmBefore, Short minBefore, BigDecimal kmAfter, Short minAfter, ForPain pain,
            java.time.Instant easedAt) {

        /** Senza l'ora: chi non la legge. */
        public Ease(BigDecimal kmBefore, Short minBefore, BigDecimal kmAfter, Short minAfter, ForPain pain) {
            this(kmBefore, minBefore, kmAfter, minAfter, pain, null);
        }

        /** Un alleggerimento che non viene da un dolore. */
        public Ease(BigDecimal kmBefore, Short minBefore, BigDecimal kmAfter, Short minAfter) {
            this(kmBefore, minBefore, kmAfter, minAfter, null, null);
        }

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
        jdbc.query("""
                SELECT e.session_id, e.km_before, e.min_before, e.km_after, e.min_after, e.pain_area, e.pain_side, e.updated_at
                FROM planned_session_eases e JOIN planned_sessions s ON s.id = e.session_id
                WHERE s.user_id = ? AND e.session_id = ANY(CAST(? AS uuid[]))
                """, rs -> {
            found.put(rs.getObject(1, UUID.class), ease(rs));
        }, userId, SqlArrays.uuids(sessionIds));
        return found;
    }

    /**
     * Le sedute dell'atleta alleggerite per questo dolore e ancora da fare, da {@code from} in avanti (03/11): quelle che
     * tornano com'erano quando il dolore passa o scende a 1 o 2. Una seduta fatta, saltata o di un giorno passato non c'è:
     * è storia.
     */
    public Map<UUID, Ease> easedFor(UUID userId, ForPain pain, java.time.LocalDate from) {
        Map<UUID, Ease> found = new HashMap<>();
        jdbc.query("""
                SELECT e.session_id, e.km_before, e.min_before, e.km_after, e.min_after, e.pain_area, e.pain_side, e.updated_at
                FROM planned_sessions s JOIN planned_session_eases e ON e.session_id = s.id
                WHERE s.user_id = ? AND s.status = 'PLANNED' AND s.planned_on >= ?
                  AND e.pain_area = ? AND e.pain_side = ?
                """, rs -> {
            found.put(rs.getObject(1, UUID.class), ease(rs));
        }, userId, java.sql.Date.valueOf(from), pain.area().name(), pain.side().name());
        return found;
    }

    /**
     * Scrive com'era prima e com'è dopo. Il «prima» lo decide chi chiama: quello di una riga che vale ancora, o la seduta
     * com'era un attimo fa se è la prima volta. Una seduta che non è dell'atleta non scrive niente.
     */
    public void remember(UUID userId, UUID sessionId, BigDecimal kmBefore, Short minBefore, BigDecimal kmAfter,
            Short minAfter) {
        remember(userId, sessionId, kmBefore, minBefore, kmAfter, minAfter, null);
    }

    /**
     * Lo stesso, con il dolore che ha alleggerito la seduta (V194), o null quando non viene da un dolore: un taglio che
     * non viene da un dolore toglie il nome di quello di prima, perché la seduta non è più solo sua.
     */
    public void remember(UUID userId, UUID sessionId, BigDecimal kmBefore, Short minBefore, BigDecimal kmAfter,
            Short minAfter, ForPain pain) {
        jdbc.update("""
                INSERT INTO planned_session_eases (session_id, km_before, min_before, km_after, min_after, pain_area,
                    pain_side)
                SELECT s.id, ?, ?, ?, ?, ?, ?
                FROM planned_sessions s WHERE s.id = ? AND s.user_id = ?
                ON CONFLICT (session_id) DO UPDATE SET km_before = EXCLUDED.km_before,
                    min_before = EXCLUDED.min_before, km_after = EXCLUDED.km_after, min_after = EXCLUDED.min_after,
                    pain_area = EXCLUDED.pain_area, pain_side = EXCLUDED.pain_side
                """, kmBefore, minBefore, kmAfter, minAfter, pain == null ? null : pain.area().name(),
                pain == null ? null : pain.side().name(), sessionId, userId);
    }

    /**
     * La seduta resta alleggerita per un altro dolore che la carica ancora (03/11): passa al suo nome, così torna
     * com'era quando passa anche quello. Una seduta che non è dell'atleta non cambia.
     */
    public void blame(UUID userId, UUID sessionId, ForPain pain) {
        jdbc.update("""
                UPDATE planned_session_eases e SET pain_area = ?, pain_side = ?
                FROM planned_sessions s WHERE e.session_id = s.id AND s.id = ? AND s.user_id = ?
                """, pain.area().name(), pain.side().name(), sessionId, userId);
    }

    /** La seduta è tornata com'era prima («annulla»): la riga se ne va. */
    public void forget(UUID userId, UUID sessionId) {
        jdbc.update("""
                DELETE FROM planned_session_eases e USING planned_sessions s
                WHERE e.session_id = s.id AND s.id = ? AND s.user_id = ?
                """, sessionId, userId);
    }

    // ---------- le sedute tolte per un dolore (V196) ----------

    /**
     * Una seduta tolta con «Toglile» per questo dolore (03/11, V196): quando passa, o scende a 1 o 2, torna in programma
     * ({@link #droppedFor}). Un'altra «Toglile» per un altro dolore riscrive il nome. Una seduta che non è dell'atleta non
     * scrive niente.
     */
    public void rememberDrop(UUID userId, UUID sessionId, ForPain pain) {
        jdbc.update("""
                INSERT INTO planned_session_drops (session_id, pain_area, pain_side)
                SELECT s.id, ?, ? FROM planned_sessions s WHERE s.id = ? AND s.user_id = ?
                ON CONFLICT (session_id) DO UPDATE SET pain_area = EXCLUDED.pain_area, pain_side = EXCLUDED.pain_side
                """, pain.area().name(), pain.side().name(), sessionId, userId);
    }

    /**
     * Le sedute dell'atleta tolte per questo dolore e ancora tolte - saltate con «ho deciso di non farlo», come le lascia
     * «Toglile» - da {@code from} in avanti: quelle che tornano in programma quando il dolore passa. Una seduta riaperta, o
     * di un giorno passato, non c'è.
     */
    public java.util.Set<UUID> droppedFor(UUID userId, ForPain pain, java.time.LocalDate from) {
        return new java.util.HashSet<>(jdbc.queryForList("""
                SELECT d.session_id
                FROM planned_sessions s JOIN planned_session_drops d ON d.session_id = s.id
                WHERE s.user_id = ? AND s.status = 'SKIPPED' AND s.skip_reason = 'CHOSE_NOT_TO' AND s.planned_on >= ?
                  AND d.pain_area = ? AND d.pain_side = ?
                """, UUID.class, userId, java.sql.Date.valueOf(from), pain.area().name(), pain.side().name()));
    }

    /**
     * Le sedute dell'atleta tolte per un dolore qualunque da {@code since} in poi, e ancora tolte, da {@code from} in avanti
     * (07/11): quelle che «Riorganizza» lo stesso giorno propone di rimettere. Conta l'ora in cui la riga è nata
     * ({@code created_at}): un dolore che passa al nome di un altro ({@link #blameDrop}) la riscrive, ma non la toglie oggi.
     */
    public java.util.Set<UUID> droppedSince(UUID userId, java.time.LocalDate from, java.time.Instant since) {
        return new java.util.HashSet<>(jdbc.queryForList("""
                SELECT d.session_id
                FROM planned_sessions s JOIN planned_session_drops d ON d.session_id = s.id
                WHERE s.user_id = ? AND s.status = 'SKIPPED' AND s.skip_reason = 'CHOSE_NOT_TO' AND s.planned_on >= ?
                  AND d.created_at >= ?
                """, UUID.class, userId, java.sql.Date.valueOf(from), java.sql.Timestamp.from(since)));
    }

    /** Resta tolta per un altro dolore che la carica ancora: passa al suo nome. Una seduta non dell'atleta non cambia. */
    public void blameDrop(UUID userId, UUID sessionId, ForPain pain) {
        jdbc.update("""
                UPDATE planned_session_drops d SET pain_area = ?, pain_side = ?
                FROM planned_sessions s WHERE d.session_id = s.id AND s.id = ? AND s.user_id = ?
                """, pain.area().name(), pain.side().name(), sessionId, userId);
    }

    /** La seduta è tornata in programma, o è tolta per una ragione che non è un dolore: la riga se ne va. */
    public void forgetDrop(UUID userId, UUID sessionId) {
        jdbc.update("""
                DELETE FROM planned_session_drops d USING planned_sessions s
                WHERE d.session_id = s.id AND s.id = ? AND s.user_id = ?
                """, sessionId, userId);
    }

    private static Ease ease(java.sql.ResultSet rs) throws java.sql.SQLException {
        String area = rs.getString(6);
        String side = rs.getString(7);
        ForPain pain = area == null || side == null ? null
                : new ForPain(BodyArea.valueOf(area), BodyArea.Side.valueOf(side));
        java.sql.Timestamp at = rs.getTimestamp(8);
        return new Ease(rs.getBigDecimal(2), shortOrNull(rs, 3), rs.getBigDecimal(4), shortOrNull(rs, 5), pain,
                at == null ? null : at.toInstant());
    }

    private static Short shortOrNull(java.sql.ResultSet rs, int column) throws java.sql.SQLException {
        short value = rs.getShort(column);
        return rs.wasNull() ? null : value;
    }
}
