package app.hybrx.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * L'avviso «Imposta il tuo piano» della home (V192): se l'atleta ha un piano aperto, e quando ha toccato l'avviso l'ultima
 * volta. L'atleta è in ogni query.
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
     * @param hasPlan  se ha un piano aperto
     */
    public record Seen(Instant tappedAt, boolean hasPlan) {
    }

    private final JdbcTemplate jdbc;

    public PlanNudgeRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Le due cose in una query, per l'apertura della home: la riga dell'atleta e un {@code EXISTS} sui suoi piani,
     * sull'indice dell'atleta di {@code macro_cycles}.
     *
     * <p>«Aperto» è lo stesso di {@code PlanBookService.isOpen}, cioè gli «Aperti» di «Piani di allenamento»: in pausa, o
     * in corso e o verso una gara del generatore (resta aperto anche dopo la gara, finché lo chiude il blocco dopo), o
     * senza fine, o con la fine da oggi in poi. Un piano fuso in un altro, finito o abbandonato non conta.
     * {@code ThePlanNudgeIT} tiene le due regole allineate.
     *
     * @param today il giorno dell'atleta, per la fine di un piano senza gara
     * @return vuoto se l'account non c'è
     */
    public Optional<Seen> of(UUID userId, LocalDate today) {
        return jdbc.query("""
                SELECT u.plan_nudge_tapped_at,
                       EXISTS (SELECT 1 FROM macro_cycles c
                                WHERE c.user_id = u.id
                                  AND (c.status = 'PAUSED'
                                       OR (c.status = 'ACTIVE'
                                           AND (c.goal IS NOT NULL OR c.open_ended OR c.race_on >= ?))))
                  FROM users u
                 WHERE u.id = ?
                """,
                (rs, n) -> {
                    Timestamp tapped = rs.getTimestamp(1);
                    return new Seen(tapped == null ? null : tapped.toInstant(), rs.getBoolean(2));
                },
                java.sql.Date.valueOf(today), userId).stream().findFirst();
    }

    /** Il tocco sull'avviso: l'istante, sopra a quello di prima. */
    public void tapped(UUID userId, Instant at) {
        jdbc.update("UPDATE users SET plan_nudge_tapped_at = ? WHERE id = ?", Timestamp.from(at), userId);
    }
}
