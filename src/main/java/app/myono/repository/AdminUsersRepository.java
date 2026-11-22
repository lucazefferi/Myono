package app.myono.repository;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * La pagina «Utenti» degli admin (DECISIONI 2026-11-21 (8), regola 9; lotto 2 di DA-FARE §97): l'elenco degli account con
 * le loro aperture, i cambi di piano e di stato, e il registro di quei cambi ({@code account_changes}, V246).
 *
 * <p><b>Non è di un atleta, di proposito</b>: è la pagina che fa vedere agli admin i dati degli altri, e solo a loro
 * ({@code AdminGate}, a ogni richiesta). Le scritture prendono l'id dell'account dall'indirizzo e lo controllano nel
 * servizio ({@code AdminUsers}), che rifiuta l'altro admin prima di arrivare qui.
 */
@Repository
public class AdminUsersRepository {

    private final JdbcTemplate jdbc;

    public AdminUsersRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Una riga dell'elenco: l'account com'è salvato, le sue aperture, e i due totali di tutto l'elenco.
     *
     * @param todayOpens le aperture di oggi
     * @param monthOpens le aperture dal primo giorno del mese
     * @param lastDay    l'ultimo giorno con un'apertura nei novanta che si tengono, o null
     * @param pending    quanti account sono in attesa, in tutto l'elenco
     * @param enrolled   quanti sono iscritti (tutti gli altri), in tutto l'elenco
     */
    public record Row(UUID id, String displayName, String email, String status, String plan, boolean adminLivesPlan,
            Instant trialEndsAt, Instant createdAt, long todayOpens, long monthOpens, LocalDate lastDay,
            long pending, long enrolled) {
    }

    /**
     * Una pagina dell'elenco, in una query sola con le aperture di ogni riga (mai una query per riga): prima chi è in
     * attesa, dal più recente; poi chi guarda, gli altri admin, e gli iscritti per piano salvato (Premium, Pro, il resto) e
     * dal più recente. L'id chiude ogni pari merito, o una riga cambia pagina fra una richiesta e l'altra.
     *
     * @param viewer      l'admin che guarda: la sua riga viene per prima fra gli iscritti
     * @param adminEmails le email di {@code ADMIN_ACCOUNTS}, minuscole: le righe degli altri admin vengono subito dopo
     * @param today       oggi, nel fuso della pagina
     * @param monthStart  il primo giorno del mese, nel fuso della pagina
     */
    public List<Row> page(UUID viewer, List<String> adminEmails, LocalDate today, LocalDate monthStart, int limit,
            int offset) {
        return jdbc.query("""
                WITH opens AS (
                    SELECT user_id,
                           COALESCE(sum(opens) FILTER (WHERE day = ?), 0) AS today_opens,
                           COALESCE(sum(opens) FILTER (WHERE day >= ?), 0) AS month_opens,
                           max(day) AS last_day
                      FROM app_opens GROUP BY user_id)
                SELECT u.id, u.display_name, u.email, u.account_status, u.plan, u.admin_lives_plan, u.trial_ends_at,
                       u.created_at,
                       COALESCE(o.today_opens, 0) AS today_opens, COALESCE(o.month_opens, 0) AS month_opens,
                       o.last_day,
                       count(*) FILTER (WHERE u.account_status = 'PENDING') OVER () AS pending,
                       count(*) FILTER (WHERE u.account_status <> 'PENDING') OVER () AS enrolled
                  FROM users u LEFT JOIN opens o ON o.user_id = u.id
                 ORDER BY CASE WHEN u.account_status = 'PENDING' THEN 0 ELSE 1 END,
                          CASE WHEN u.id = ? THEN 0 WHEN lower(u.email) = ANY(CAST(? AS text[])) THEN 1 ELSE 2 END,
                          CASE u.plan WHEN 'PREMIUM' THEN 0 WHEN 'PRO' THEN 1 ELSE 2 END,
                          u.created_at DESC, u.id
                 LIMIT ? OFFSET ?
                """, (rs, n) -> {
                    Timestamp trial = rs.getTimestamp("trial_ends_at");
                    Date last = rs.getDate("last_day");
                    return new Row(rs.getObject("id", UUID.class), rs.getString("display_name"), rs.getString("email"),
                            rs.getString("account_status"), rs.getString("plan"), rs.getBoolean("admin_lives_plan"),
                            trial == null ? null : trial.toInstant(), rs.getTimestamp("created_at").toInstant(),
                            rs.getLong("today_opens"), rs.getLong("month_opens"),
                            last == null ? null : last.toLocalDate(), rs.getLong("pending"), rs.getLong("enrolled"));
                }, Date.valueOf(today), Date.valueOf(monthStart), viewer, adminEmails.toArray(String[]::new), limit,
                offset);
    }

    /** L'account di un id, com'è salvato, per chi lo cambia; null se non c'è. */
    public record Account(UUID id, String email, String status, String plan, boolean adminLivesPlan,
            Instant trialEndsAt) {
    }

    /** Legge l'account da cambiare, con il lucchetto della riga: due cambi insieme non leggono lo stesso «prima». */
    public Account lockForChange(UUID id) {
        List<Account> found = jdbc.query("""
                SELECT id, email, account_status, plan, admin_lives_plan, trial_ends_at FROM users WHERE id = ? FOR UPDATE
                """, (rs, n) -> {
                    Timestamp trial = rs.getTimestamp("trial_ends_at");
                    return new Account(rs.getObject("id", UUID.class), rs.getString("email"),
                            rs.getString("account_status"), rs.getString("plan"), rs.getBoolean("admin_lives_plan"),
                            trial == null ? null : trial.toInstant());
                }, id);
        return found.isEmpty() ? null : found.getFirst();
    }

    /**
     * Il piano salvato, da adesso: il piano, il giorno da cui parte il suo mese (DECISIONI 2026-11-22 (6), punto 4) e, per
     * un admin, che lo vive com'è. Un'istruzione sola e non il salvataggio dell'entità, che {@code plan_since} non lo
     * scrive (S-101).
     */
    public void setPlan(UUID id, String plan, boolean livesPlan, Instant since) {
        jdbc.update("UPDATE users SET plan = ?, plan_since = ?, admin_lives_plan = ? WHERE id = ?",
                plan, Timestamp.from(since), livesPlan, id);
    }

    /** L'admin torna «Senza limiti»: il piano salvato resta com'è, per quando sceglierà di nuovo di viverlo. */
    public void liveWithoutLimits(UUID id) {
        jdbc.update("UPDATE users SET admin_lives_plan = false WHERE id = ?", id);
    }

    /**
     * Attiva un account in attesa, e solo se è ancora in attesa: un doppio tocco o un account sospeso nel frattempo non
     * cambiano niente.
     *
     * @return se l'account è stato attivato adesso
     */
    public boolean activate(UUID id) {
        return jdbc.update("UPDATE users SET account_status = 'ACTIVE' WHERE id = ? AND account_status = 'PENDING'",
                id) == 1;
    }

    /** Una riga del registro dei cambi: chi, a chi, cosa, prima e dopo. Il momento lo scrive il database. */
    public void recordChange(UUID changeId, UUID actor, UUID target, String what, String before, String after) {
        jdbc.update("""
                INSERT INTO account_changes (id, user_id, actor_id, what, before_value, after_value)
                VALUES (?, ?, ?, ?, ?, ?)
                """, changeId, target, actor, what, before, after);
    }
}
