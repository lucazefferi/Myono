package app.myono.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import app.myono.dto.NutritionTrendView.Point;
import app.myono.dto.PhoneHistoryView.Unit;

/**
 * Lo storico dell'alimentazione per periodo (Luca, 30/10: «un grafico con storico dei macro assunti, con i loro rispettivi
 * colori», e il selettore Macro / Kcal), contato dal database.
 *
 * <p><b>Un giorno somma come lo somma la carta</b> ({@code NutritionDay}): i pasti del giorno, un numero mancante conta
 * zero, i grammi arrotondati all'intero. Una seconda somma che arrotonda in un altro modo è il modo in cui lo storico e la
 * carta finiscono per dire due cose diverse sullo stesso martedì: {@code TheNutritionHistoryAddsUpLikeTheCardIT} le
 * confronta. <b>Un giorno senza pasti non entra nella media</b> e non vale zero: chi si dimentica di registrare una cena
 * non ha mangiato zero calorie. Ogni query è una finestra di date sull'indice con cui la tabella è nata
 * ({@code user_id, logged_on DESC}).
 */
@Repository
public class NutritionHistoryRepository {

    /** I giorni con pasti fra {@code since} e il giorno prima di {@code until}: tre parametri, l'atleta e le due date. */
    private static final String DAYS = """
            SELECT logged_on AS day,
                   COALESCE(SUM(kcal), 0) AS k,
                   ROUND(COALESCE(SUM(carbs_g), 0)) AS c,
                   ROUND(COALESCE(SUM(protein_g), 0)) AS p,
                   ROUND(COALESCE(SUM(fat_g), 0)) AS f
              FROM nutrition_entries
             WHERE user_id = ? AND logged_on >= ? AND logged_on < ?
             GROUP BY logged_on""";

    private final JdbcTemplate jdbc;

    public NutritionHistoryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * I punti della curva: un giorno, o la media dei giorni con pasti di una settimana (da lunedì) o di un mese.
     *
     * @param until il giorno dopo l'ultimo che conta: oggi, che è ancora in corso, resta fuori
     */
    public List<Point> points(UUID userId, LocalDate since, LocalDate until, Unit unit) {
        // L'unità è una parola nostra (Unit.sql), non un parametro: date_trunc con un parametro scritto nel SELECT e nel
        // GROUP BY sono due espressioni per PostgreSQL. Si raggruppa per l'alias.
        return jdbc.query("WITH d AS (" + DAYS + ")\n"
                + "SELECT CAST(date_trunc('" + unit.sql() + "', day) AS date) AS period, COUNT(*) AS days,"
                + " AVG(k) AS k, AVG(c) AS c, AVG(p) AS p, AVG(f) AS f\n"
                + "  FROM d GROUP BY period ORDER BY period",
                (row, index) -> new Point(row.getObject("period", LocalDate.class), row.getInt("days"),
                        decimal(row.getBigDecimal("k")), decimal(row.getBigDecimal("c")), decimal(row.getBigDecimal("p")),
                        decimal(row.getBigDecimal("f"))),
                userId, since, until);
    }

    /** Il primo giorno con un pasto prima di {@code until}, o vuoto. */
    public Optional<LocalDate> firstDay(UUID userId, LocalDate until) {
        return Optional.ofNullable(jdbc.queryForObject(
                "SELECT MIN(logged_on) FROM nutrition_entries WHERE user_id = ? AND logged_on < ?", LocalDate.class,
                userId, until));
    }

    private static BigDecimal decimal(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
