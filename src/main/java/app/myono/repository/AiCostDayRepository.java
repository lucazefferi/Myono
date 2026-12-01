package app.myono.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import app.myono.dto.AdminCostsPage.Grain;
import app.myono.dto.AdminCostsPage.Period;

/**
 * La spesa del modello giorno per giorno ({@code ai_cost_days}, V270) e quello che serve a scriverla: la pagina «Costi» degli
 * admin (01/12, Davide; DECISIONI 2026-12-01 (15)).
 *
 * <p><b>Non è di un atleta, di proposito</b>, come {@code AiCallRepository.spendByModelAcrossAllUsers}: somme di tutta l'app,
 * mai un id o una riga di qualcuno. La legge solo una pagina sotto {@code /admin/} ({@code AdminGate}).
 *
 * <p><b>Il giorno è quello di Roma</b> ({@code RenewalMonth.ZONE}), scritto nel testo della query e non passato come
 * parametro: lo stesso parametro due volte, nel {@code SELECT} e nel {@code GROUP BY}, sono due parametri per PostgreSQL
 * (src/main/java/app/myono/repository/CLAUDE.md).
 */
@Repository
public class AiCostDayRepository {

    private final JdbcTemplate jdbc;

    public AiCostDayRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Quanto hanno speso le chiamate di un giorno di Roma con un modello: i token in entrata (cache compresa), di cui in
     * cache, in uscita, e quante righe. I dollari li fa {@code AiSpendMeter}, che ha i prezzi.
     *
     * @param model il modello, o null per una riga senza (un turno interrotto, un embedding: il prezzo della chat)
     */
    public record DayModelSpend(LocalDate day, String model, long input, long cached, long output, long calls) {
    }

    private static final String SPEND_BY_DAY_AND_MODEL = """
            SELECT CAST(created_at AT TIME ZONE 'Europe/Rome' AS date) AS day, model,
                   COALESCE(SUM(input_tokens), 0) AS input, COALESCE(SUM(cached_input_tokens), 0) AS cached,
                   COALESCE(SUM(output_tokens), 0) AS output, count(*) AS calls
            FROM ai_calls
            WHERE created_at >= ? AND created_at < ?
            GROUP BY day, model
            ORDER BY day, model
            """;

    /**
     * Il registro delle chiamate fra due istanti, sommato per giorno di Roma e modello, in una query sola: per la notte, che
     * scrive ieri e i giorni ancora nel registro che la tabella non ha, e per la pagina, che conta dal vivo i giorni non
     * ancora scritti. Sull'indice {@code (created_at, feature)} di V65.
     *
     * @param from l'inizio del primo giorno, compreso
     * @param to   l'inizio del giorno dopo l'ultimo, escluso
     */
    public List<DayModelSpend> spendByDayAndModel(Instant from, Instant to) {
        return jdbc.query(SPEND_BY_DAY_AND_MODEL, (rs, n) -> new DayModelSpend(rs.getObject("day", LocalDate.class),
                rs.getString("model"), rs.getLong("input"), rs.getLong("cached"), rs.getLong("output"),
                rs.getLong("calls")), Timestamp.from(from), Timestamp.from(to));
    }

    private static final String PRO_USERS = """
            SELECT count(*) FROM users
            WHERE plan = 'PRO'
              AND NOT (lower(email) = ANY(CAST(? AS text[])) AND account_status = 'ACTIVE' AND NOT admin_lives_plan)
            """;

    /**
     * Quanti account hanno adesso il Pro come piano in vigore, con la regola di {@code AthletePlans.inForce} in una query
     * sola, mai un piano chiesto per account: il Pro salvato è Pro (la prova è solo del Gratuito), tranne un admin che non
     * vive il suo piano, che è «Senza limiti». Admin vuol dire in elenco e attivo, come {@code AdminAccounts.isAdmin}.
     *
     * @param adminEmails le email di {@code ADMIN_ACCOUNTS}, minuscole ({@code AdminAccounts.emails})
     */
    public int countProUsers(List<String> adminEmails) {
        Integer count = jdbc.queryForObject(PRO_USERS, Integer.class,
                (Object) (adminEmails == null ? new String[0] : adminEmails.toArray(String[]::new)));
        return count == null ? 0 : count;
    }

    private static final String WRITE_DAY = """
            INSERT INTO ai_cost_days (day, dollars, calls, input_tokens, cached_tokens, output_tokens, pro_users)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT (day) DO UPDATE SET dollars = EXCLUDED.dollars, calls = EXCLUDED.calls,
                input_tokens = EXCLUDED.input_tokens, cached_tokens = EXCLUDED.cached_tokens,
                output_tokens = EXCLUDED.output_tokens,
                pro_users = COALESCE(EXCLUDED.pro_users, ai_cost_days.pro_users)
            """;

    /**
     * Scrive un giorno finito, o lo riscrive se c'è già: la notte lo fa per ieri, con il registro intero di quel giorno. Un
     * {@code proUsers} nullo non cancella quello che la riga aveva: un numero saputo non diventa «non si sa».
     */
    public void writeDay(LocalDate day, Totals totals, Integer proUsers) {
        jdbc.update(WRITE_DAY, Date.valueOf(day), totals.dollars(), (int) Math.min(Integer.MAX_VALUE, totals.calls()),
                totals.input(), totals.cached(), totals.output(), proUsers);
    }

    private static final String FILL_DAY = """
            INSERT INTO ai_cost_days (day, dollars, calls, input_tokens, cached_tokens, output_tokens, pro_users)
            VALUES (?, ?, ?, ?, ?, ?, NULL)
            ON CONFLICT (day) DO NOTHING
            """;

    /**
     * Scrive un giorno passato solo se la tabella non lo ha, senza i Pro (non si sa quanti erano): il riempimento dei giorni
     * ancora nel registro. Una riga che c'è già non si tocca - il suo giorno può essere già mezzo tolto dal registro.
     *
     * @return se la riga è stata scritta
     */
    public boolean fillDay(LocalDate day, Totals totals) {
        return jdbc.update(FILL_DAY, Date.valueOf(day), totals.dollars(), (int) Math.min(Integer.MAX_VALUE, totals.calls()),
                totals.input(), totals.cached(), totals.output()) > 0;
    }

    /** Le somme di un giorno, o di un periodo: dollari, chiamate e token. */
    public record Totals(BigDecimal dollars, long calls, long input, long cached, long output) {

        public static final Totals NOTHING = new Totals(BigDecimal.ZERO, 0, 0, 0, 0);

        public Totals plus(Totals other) {
            return new Totals(dollars.add(other.dollars), calls + other.calls, input + other.input, cached + other.cached,
                    output + other.output);
        }
    }

    private static final String WRITTEN_DAYS = "SELECT day FROM ai_cost_days WHERE day >= ? AND day <= ? ORDER BY day";

    /** I giorni fra due date (comprese) che la tabella ha già: per sapere quali mancano, senza leggere il registro. */
    public List<LocalDate> writtenDays(LocalDate from, LocalDate to) {
        return jdbc.query(WRITTEN_DAYS, (rs, n) -> rs.getObject("day", LocalDate.class), Date.valueOf(from),
                Date.valueOf(to));
    }

    /** L'ultimo valore saputo dei Pro di un gruppo di giorni: quello del giorno più recente che lo ha. */
    private static final String LAST_PRO =
            "(array_agg(pro_users ORDER BY day DESC) FILTER (WHERE pro_users IS NOT NULL))[1] AS pro_users";

    private static final String BY_DAY = "SELECT day AS start, dollars, pro_users FROM ai_cost_days"
            + " WHERE day >= ? AND day <= ? ORDER BY day";

    private static final String BY_WEEK = "SELECT CAST(date_trunc('week', day) AS date) AS start, SUM(dollars) AS dollars, "
            + LAST_PRO + " FROM ai_cost_days WHERE day >= ? AND day <= ?"
            + " GROUP BY start ORDER BY start";

    private static final String BY_MONTH = "SELECT CAST(date_trunc('month', day) AS date) AS start, SUM(dollars) AS dollars, "
            + LAST_PRO + " FROM ai_cost_days WHERE day >= ? AND day <= ?"
            + " GROUP BY start ORDER BY start";

    /**
     * I giorni scritti fra due date (comprese), raggruppati nel database: un giorno, una settimana dal lunedì o un mese per
     * riga, dal più vecchio, con i Pro dell'ultimo giorno che li sa. Le somme e l'ultimo valore dei Pro le fa PostgreSQL;
     * tre istruzioni intere scelte dal grano, mai un pezzo di SQL incollato (src/main/java/app/myono/repository/CLAUDE.md).
     */
    public List<Period> periods(Grain grain, LocalDate from, LocalDate to) {
        String sql = switch (grain) {
            case DAY -> BY_DAY;
            case WEEK -> BY_WEEK;
            case MONTH -> BY_MONTH;
        };
        return jdbc.query(sql, (rs, n) -> new Period(rs.getObject("start", LocalDate.class),
                rs.getBigDecimal("dollars"), rs.getObject("pro_users", Integer.class)), Date.valueOf(from),
                Date.valueOf(to));
    }
}
