package app.myono.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import app.myono.dto.PhoneHistoryView.Averages;
import app.myono.dto.PhoneHistoryView.Point;
import app.myono.dto.PhoneHistoryView.Unit;
import app.myono.model.PhoneFigure;

/**
 * L'andamento dei numeri del telefono: le medie e i punti della curva, contati dal database (23/10).
 *
 * <p>Un giorno conta una volta, con la sua lettura più recente: due telefoni che leggono lo stesso martedì non lo
 * sommano, come {@link HealthStepsRepository#latest} e {@link HealthSleepRepository#averageSince}. Un giorno senza
 * lettura non entra nella media, e non vale zero. Ogni query è una finestra di date sull'indice con cui le due tabelle
 * sono nate ({@code user_id, day DESC}), lunga al più quanto le righe si tengono (dodici mesi, S-188).
 */
@Repository
public class PhoneHistoryRepository {

    private static final String STEPS_DAYS = """
            SELECT DISTINCT ON (day) day, steps AS v, NULL::int AS a
              FROM health_daily_steps
             WHERE user_id = ? AND day >= ? AND day < ?
             ORDER BY day, observed_at DESC""";

    private static final String CALORIES_DAYS = """
            SELECT DISTINCT ON (day) day, active_kcal + basal_kcal AS v, active_kcal AS a
              FROM health_daily_steps
             WHERE user_id = ? AND day >= ? AND day < ?
               AND active_kcal IS NOT NULL AND basal_kcal IS NOT NULL
             ORDER BY day, observed_at DESC""";

    private static final String SLEEP_DAYS = """
            SELECT DISTINCT ON (day) day, minutes_asleep AS v, NULL::int AS a
              FROM health_sleep_nights
             WHERE user_id = ? AND day >= ? AND day < ?
             ORDER BY day, (provider = 'MANUAL') DESC, observed_at DESC""";

    private static final String RESTING_DAYS = """
            SELECT DISTINCT ON (day) day, resting_bpm AS v, NULL::int AS a
              FROM health_heart_days
             WHERE user_id = ? AND day >= ? AND day < ? AND resting_bpm IS NOT NULL
             ORDER BY day, observed_at DESC""";

    private static final String HRV_DAYS = """
            SELECT DISTINCT ON (day) h.day, h.hrv_ms AS v, NULL::int AS a
              FROM health_heart_days h
             WHERE h.user_id = ? AND h.day >= ? AND h.day < ? AND h.hrv_ms IS NOT NULL
               AND h.provider = (SELECT last.provider FROM health_heart_days last
                                  WHERE last.user_id = h.user_id AND last.hrv_ms IS NOT NULL
                                  ORDER BY last.day DESC, last.observed_at DESC LIMIT 1)
             ORDER BY h.day, h.observed_at DESC""";

    /**
     * The last days of the four figures the home draws as small lines, in one query: {@code f} is the figure's slug,
     * then the day and the number. Twelve parameters, three per figure as in {@link #days}.
     */
    private static final String LAST_WEEK = "WITH c AS (" + CALORIES_DAYS + "), s AS (" + STEPS_DAYS + "), n AS ("
            + SLEEP_DAYS + "), hr AS (" + HRV_DAYS + ")\n"
            + "SELECT 'calorie' AS f, day, v FROM c UNION ALL SELECT 'passi', day, v FROM s"
            + " UNION ALL SELECT 'sonno', day, v FROM n UNION ALL SELECT 'hrv', day, v FROM hr";

    private final JdbcTemplate jdbc;

    public PhoneHistoryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * I giorni letti fra {@code since} e il giorno prima di {@code until}, uno per giorno: {@code day}, il numero
     * {@code v} e, per le calorie, le attive {@code a}. Tre parametri, in quest'ordine: l'atleta, {@code since},
     * {@code until}. The HRV keeps only the provider that sent the latest one: SDNN and RMSSD
     * on one curve would be two scales read as one.
     */
    private static String days(PhoneFigure figure) {
        return switch (figure) {
            case STEPS -> STEPS_DAYS;
            case CALORIES -> CALORIES_DAYS;
            case SLEEP -> SLEEP_DAYS;
            case RESTING -> RESTING_DAYS;
            case HRV -> HRV_DAYS;
        };
    }

    /** The latest day read in the window, with its value, or empty. Same three parameters as the curve. */
    public Optional<Point> lastDay(UUID userId, PhoneFigure figure, LocalDate since, LocalDate until) {
        return jdbc.query("WITH d AS (" + days(figure) + ")\nSELECT day, v FROM d ORDER BY day DESC LIMIT 1",
                (row, index) -> new Point(row.getObject("day", LocalDate.class), 1, row.getBigDecimal("v"), null),
                userId, since, until).stream().findFirst();
    }

    /**
     * Le medie degli ultimi sette giorni, degli ultimi trenta e di tutta la finestra, o vuoto se non c'è nessun giorno.
     *
     * @param since     il primo giorno della finestra
     * @param until     il giorno dopo l'ultimo che conta (oggi, per passi e calorie: la giornata non è finita)
     * @param weekFrom  il primo giorno degli ultimi sette
     * @param monthFrom il primo giorno degli ultimi trenta
     */
    public Optional<Averages> averages(UUID userId, PhoneFigure figure, LocalDate since, LocalDate until,
            LocalDate weekFrom, LocalDate monthFrom) {
        return jdbc.query("WITH d AS (" + days(figure) + """
                )
                SELECT MIN(day) AS first, COUNT(*)::int AS days, AVG(v) AS v_all,
                       COUNT(*) FILTER (WHERE day >= ?)::int AS week_days, AVG(v) FILTER (WHERE day >= ?) AS v_week,
                       COUNT(*) FILTER (WHERE day >= ?)::int AS month_days, AVG(v) FILTER (WHERE day >= ?) AS v_month
                  FROM d
                """, PhoneHistoryRepository::averages,
                userId, since, until, weekFrom, weekFrom, monthFrom, monthFrom)
                .stream().filter(java.util.Objects::nonNull).findFirst();
    }

    private static Averages averages(ResultSet row, int index) throws SQLException {
        if (row.getInt("days") == 0) {
            return null;
        }
        return new Averages(row.getObject("first", LocalDate.class), row.getInt("days"), row.getBigDecimal("v_all"),
                row.getInt("week_days"), row.getBigDecimal("v_week"), row.getInt("month_days"),
                row.getBigDecimal("v_month"));
    }

    /**
     * I punti della curva fra {@code since} e il giorno prima di {@code until}, dal più vecchio: un giorno ciascuno, o la
     * media dei giorni letti di una settimana (da lunedì, {@code date_trunc('week')}) o di un mese.
     */
    public List<Point> points(UUID userId, PhoneFigure figure, LocalDate since, LocalDate until, Unit unit) {
        // L'unità è una parola nostra (Unit.sql), non un parametro: tre valori soli, e date_trunc con un parametro scritto
        // due volte (nel SELECT e nel GROUP BY) sono due espressioni per PostgreSQL. Si raggruppa per l'alias.
        return jdbc.query("WITH d AS (" + days(figure) + ")\n"
                + "SELECT CAST(date_trunc('" + unit.sql() + "', day) AS date) AS period, COUNT(*)::int AS days,"
                + " AVG(v) AS v, AVG(a) AS a\n"
                + "  FROM d GROUP BY period ORDER BY period",
                (row, index) -> new Point(row.getObject("period", LocalDate.class), row.getInt("days"),
                        row.getBigDecimal("v"), row.getBigDecimal("a")),
                userId, since, until);
    }

    /** One day of one figure, for the home's small lines. */
    public record FigureDay(String figure, LocalDate day, BigDecimal value) {
    }

    /** The days of calories, steps, sleep and HRV from {@code since} to the day before {@code until}, in one query. */
    public List<FigureDay> lastWeek(UUID userId, LocalDate since, LocalDate until) {
        return jdbc.query(LAST_WEEK,
                (row, index) -> new FigureDay(row.getString("f"), row.getObject("day", LocalDate.class),
                        row.getBigDecimal("v")),
                userId, since, until, userId, since, until, userId, since, until, userId, since, until);
    }
}
