package app.myono.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Il bilancio di ogni giorno: l'obiettivo di calorie e le attive di quel giorno, tenuti da quando c'è il grafico «Deficit e
 * surplus» dello storico (V271, 01/12; Luca: <i>«tieni i dati che servono di conseguenza a partire da oggi»</i>).
 *
 * <p>Una riga per atleta e giorno alimentare, scritta ogni volta che la carta del cibo si disegna, e riscritta solo se un
 * numero è cambiato: l'ultimo disegno del giorno è quello che resta. Le assunte non stanno qui: si sommano dai pasti, come
 * sempre ({@link NutritionHistoryRepository}).
 */
@Repository
public class NutritionDayBalances {

    /** I tetti del {@code CHECK} della tabella: un numero fuori si tiene al bordo, mai un 500 sulla home. */
    private static final int MOST_TARGET = 20_000;
    private static final int MOST_ACTIVE = 30_000;

    private final JdbcTemplate jdbc;

    public NutritionDayBalances(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * {@link #record}, dopo e fuori dalla richiesta: sull'esecutore degli {@code @Async}, il migliore sforzo di tutti. La carta
     * si disegna dentro la transazione di sola lettura della home, e la scrittura lì dentro falliva e la portava giù tutta -
     * un 500 sulla home, visto da {@code TheHomeCountsItsQueriesIT} prima del rilascio. Una scrittura persa (la coda piena, il
     * database che non risponde) è un giorno che resta com'era all'ultimo disegno riuscito, mai una pagina che non si apre.
     */
    @org.springframework.scheduling.annotation.Async
    public void recordLater(UUID userId, LocalDate day, Integer targetKcal, int activeKcal) {
        try {
            record(userId, day, targetKcal, activeKcal);
        } catch (org.springframework.dao.DataAccessException failed) {
            org.slf4j.LoggerFactory.getLogger(NutritionDayBalances.class)
                    .warn("Nutrition day balance not recorded: {}", failed.getClass().getSimpleName());
        }
    }

    /**
     * Un giorno, com'è adesso. Uno statement solo, in una transazione sua (fuori da ogni altra: si chiama da
     * {@link #recordLater}), che non scrive niente se i due numeri sono quelli di prima: la carta si disegna a ogni visita della
     * home, e una riga riscritta a ogni visita sarebbe un aggiornamento per niente.
     *
     * @param targetKcal l'obiettivo di oggi, o null senza peso sul profilo
     * @param activeKcal le attive di oggi che la carta toglie dal mangiato
     */
    public void record(UUID userId, LocalDate day, Integer targetKcal, int activeKcal) {
        Integer target = targetKcal == null ? null : Math.max(0, Math.min(MOST_TARGET, targetKcal));
        int active = Math.max(0, Math.min(MOST_ACTIVE, activeKcal));
        jdbc.update("""
                INSERT INTO nutrition_day_balances (user_id, day, target_kcal, active_kcal) VALUES (?, ?, ?, ?)
                ON CONFLICT (user_id, day) DO UPDATE SET target_kcal = EXCLUDED.target_kcal, active_kcal = EXCLUDED.active_kcal
                 WHERE nutrition_day_balances.target_kcal IS DISTINCT FROM EXCLUDED.target_kcal
                    OR nutrition_day_balances.active_kcal <> EXCLUDED.active_kcal""",
                userId, day, target, active);
    }

    /** Un giorno tenuto: l'obiettivo, o null, e le attive. */
    public record Day(LocalDate day, Integer targetKcal, int activeKcal) {
    }

    /** I giorni tenuti fra {@code since} e {@code until} compresi, dal più vecchio: una finestra sulla chiave primaria. */
    @Transactional(readOnly = true)
    public List<Day> between(UUID userId, LocalDate since, LocalDate until) {
        return jdbc.query("""
                SELECT day, target_kcal, active_kcal FROM nutrition_day_balances
                 WHERE user_id = ? AND day >= ? AND day <= ? ORDER BY day""",
                (row, index) -> new Day(row.getObject("day", LocalDate.class),
                        (Integer) row.getObject("target_kcal"), row.getInt("active_kcal")),
                userId, since, until);
    }

    /** Il primo giorno tenuto, o null: dove comincia «Tutto». */
    @Transactional(readOnly = true)
    public LocalDate firstDay(UUID userId) {
        return jdbc.queryForObject("SELECT MIN(day) FROM nutrition_day_balances WHERE user_id = ?", LocalDate.class, userId);
    }
}
