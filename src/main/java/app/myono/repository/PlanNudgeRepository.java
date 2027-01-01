package app.myono.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * L'avviso «Imposta il tuo piano» della home (V192): se l'atleta ha un piano - aperto, o di sedute scritte a mano - e quando
 * ha toccato l'avviso l'ultima volta. L'atleta è in ogni query.
 *
 * <p>JDBC e non l'entità dell'account: la colonna la scrive un gesto solo, e un {@code UPDATE} suo non passa da
 * {@code UserAccount}, che la home e il profilo salvano da altri gesti (src/main/java/CLAUDE.md, «due gesti»).
 */
@Repository
public class PlanNudgeRepository {

    /**
     * Quello che decide l'avviso.
     *
     * @param tappedAt l'ultimo tocco, o null se non l'ha mai toccato
     * @param hasPlan  se ha un piano aperto, o una seduta scritta a mano ancora da fare da oggi in poi
     * @param finished the plan whose weeks are over, with nothing started since, or null (01/01)
     * @param weeks    how many weeks it was
     */
    public record Seen(Instant tappedAt, boolean hasPlan, UUID finished, int weeks) {

        public Seen(Instant tappedAt, boolean hasPlan) {
            this(tappedAt, hasPlan, null, 0);
        }
    }

    /** How long after its end a plan still asks for the one that follows it: two months later the progress is another story. */
    public static final int FINISHED_DAYS = 60;

    private final JdbcTemplate jdbc;

    public PlanNudgeRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Le due cose in una query, per l'apertura della home: la riga dell'atleta e due {@code EXISTS}, sui suoi piani
     * (l'indice dell'atleta di {@code macro_cycles}) e sulle sue sedute ({@code idx_planned_sessions_user_day}).
     *
     * <p>Ha un piano chi ha <b>un piano aperto</b>, lo stesso di {@code PlanBookService.isOpen}, cioè gli «Aperti» di «Piani
     * di allenamento»: in pausa, o in corso e o verso una gara del generatore (resta aperto anche dopo la gara, finché lo
     * chiude il blocco dopo), o senza fine, o con la fine da oggi in poi. Un piano fuso in un altro, finito o abbandonato
     * non conta.
     *
     * <p>Oppure <b>una seduta scritta a mano ancora da fare, da oggi in poi</b> (Luca, 02/11: <i>«Le sedute scritte a mano
     * devono contare come piano»</i>): una riga di {@code planned_sessions} che nessun piano ha scritto
     * ({@code macro_cycle_id} nullo: «Aggiungi attività» della home e del calendario, una scheda messa in calendario, una
     * seduta proposta dal coach e confermata in chat), {@code PLANNED}, con il giorno da oggi in avanti. La stessa forma
     * della fine di un piano «da oggi in poi»: chi si scrive le sedute a mano ha un piano finché ne ha una davanti. Le
     * passate sono la storia e non un piano, una fatta o saltata non è più davanti, e le sedute di un piano chiuso portano
     * ancora il suo id, quindi non diventano «a mano».
     *
     * <p>{@code ThePlanNudgeIT} tiene allineate le regole dei piani e prova le sedute: il bordo di oggi, le fatte, le
     * saltate, quelle di un piano e quelle di un altro atleta.
     *
     * @param today il giorno dell'atleta, per la fine di un piano senza gara e per le sedute ancora davanti
     * @return vuoto se l'account non c'è
     */
    public Optional<Seen> of(UUID userId, LocalDate today) {
        java.sql.Date day = java.sql.Date.valueOf(today);
        return jdbc.query("""
                SELECT u.plan_nudge_tapped_at,
                       EXISTS (SELECT 1 FROM macro_cycles c
                                WHERE c.user_id = u.id
                                  AND (c.status = 'PAUSED'
                                       OR (c.status = 'ACTIVE'
                                           AND (c.goal IS NOT NULL OR c.open_ended OR c.race_on >= ?))))
                       OR EXISTS (SELECT 1 FROM planned_sessions s
                                   WHERE s.user_id = u.id
                                     AND s.planned_on >= ?
                                     AND s.status = 'PLANNED'
                                     AND s.macro_cycle_id IS NULL),
                       f.id, CAST(CEIL((f.race_on - f.started_on + 1) / 7.0) AS integer)
                  FROM users u
                  LEFT JOIN LATERAL (
                       SELECT c.id, c.race_on, c.started_on
                         FROM macro_cycles c
                        WHERE c.user_id = u.id AND c.kind = 'GENERATED' AND c.goal IS NULL AND NOT c.open_ended
                          AND c.purposes = 'IMPROVE_SPORT' AND c.status IN ('ACTIVE', 'FINISHED')
                          AND c.race_on < ? AND c.race_on >= ?
                          AND NOT EXISTS (SELECT 1 FROM macro_cycles later
                                           WHERE later.user_id = u.id AND later.created_at > c.created_at
                                             AND later.status IN ('ACTIVE', 'PAUSED', 'FINISHED'))
                        ORDER BY c.race_on DESC
                        LIMIT 1) f ON TRUE
                 WHERE u.id = ?
                """,
                (rs, n) -> {
                    Timestamp tapped = rs.getTimestamp(1);
                    return new Seen(tapped == null ? null : tapped.toInstant(), rs.getBoolean(2),
                            rs.getObject(3, UUID.class), rs.getInt(4));
                },
                day, day, day, java.sql.Date.valueOf(today.minusDays(FINISHED_DAYS)), userId).stream().findFirst();
    }

    /** Il tocco sull'avviso: l'istante, sopra a quello di prima. */
    public void tapped(UUID userId, Instant at) {
        jdbc.update("UPDATE users SET plan_nudge_tapped_at = ? WHERE id = ?", Timestamp.from(at), userId);
    }
}
