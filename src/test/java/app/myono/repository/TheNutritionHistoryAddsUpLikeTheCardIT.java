package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.dto.NutritionDay;
import app.myono.dto.NutritionTrendView.Point;
import app.myono.dto.PhoneHistoryView.Unit;

/**
 * Lo storico dell'alimentazione (30/10) somma un giorno come la carta ({@link NutritionDay}): i pasti, un numero mancante
 * zero, i grammi arrotondati all'intero. E una media conta solo i giorni con pasti, dell'atleta, nella finestra.
 */
@SpringBootTest
@RequiresDocker
class TheNutritionHistoryAddsUpLikeTheCardIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private NutritionHistoryRepository history;

    /** Lunedì 19 ottobre. */
    private static final LocalDate MONDAY = LocalDate.of(2026, 10, 19);

    @Test
    @DisplayName("un giorno come la carta; la settimana è la media dei giorni con pasti; gli altri atleti e oggi fuori")
    void itAddsUpLikeTheCard() {
        jdbc.update("DELETE FROM users");
        UUID athlete = app.myono.ItUsers.insert(jdbc, "eats");
        UUID other = app.myono.ItUsers.insert(jdbc, "other");
        // Lunedì: due pasti, uno senza grassi e uno senza calorie, con i mezzi grammi che arrotondano.
        meal(athlete, MONDAY, 800, "100.5", "40.2", "20.4");
        meal(athlete, MONDAY, null, "50.0", "30.0", null);
        // Mercoledì: un pasto. Martedì niente: non conta come zero.
        meal(athlete, MONDAY.plusDays(2), 2000, "250", "120", "60");
        meal(other, MONDAY, 9999, "999", "999", "999");
        meal(athlete, MONDAY.plusDays(4), 5000, "500", "500", "500");

        NutritionDay monday = new NutritionDay(MONDAY, List.of(
                entry(800, "100.5", "40.2", "20.4"), entry(null, "50.0", "30.0", null)),
                new NutritionDay.Targets(null, null, null, null, false, false));
        List<Point> days = history.points(athlete, MONDAY, MONDAY.plusDays(4), Unit.DAY);

        assertThat(days).extracting(Point::from).containsExactly(MONDAY, MONDAY.plusDays(2));
        Point first = days.get(0);
        assertThat(first.kcalRounded()).isEqualTo(monday.totalKcal());
        assertThat(first.carbsRounded()).isEqualTo(monday.totalCarbsG().intValue());
        assertThat(first.proteinRounded()).isEqualTo(monday.totalProteinG().intValue());
        assertThat(first.fatRounded()).isEqualTo(monday.totalFatG().intValue());

        List<Point> week = history.points(athlete, MONDAY, MONDAY.plusDays(4), Unit.WEEK);
        assertThat(week).singleElement().satisfies(p -> {
            assertThat(p.from()).isEqualTo(MONDAY);
            assertThat(p.days()).as("lunedì e mercoledì, non venerdì (fuori) né martedì (vuoto)").isEqualTo(2);
            assertThat(p.kcalRounded()).isEqualTo(1400);
        });
        assertThat(history.firstDay(athlete, MONDAY.plusDays(4))).contains(MONDAY);
        assertThat(history.firstDay(athlete, MONDAY)).isEmpty();
    }

    private static NutritionDay.Entry entry(Integer kcal, String c, String p, String f) {
        return new NutritionDay.Entry(UUID.randomUUID(), "pasto", kcal, c == null ? null : new BigDecimal(c),
                p == null ? null : new BigDecimal(p), f == null ? null : new BigDecimal(f), null, false, null);
    }

    private void meal(UUID athlete, LocalDate day, Integer kcal, String c, String p, String f) {
        jdbc.update("""
                INSERT INTO nutrition_entries (id, user_id, logged_on, description, source, created_at, kcal, carbs_g,
                                               protein_g, fat_g)
                VALUES (?, ?, ?, 'pasto', 'TEXT', now(), ?, ?, ?, ?)
                """, UUID.randomUUID(), athlete, day, kcal, c == null ? null : new BigDecimal(c),
                p == null ? null : new BigDecimal(p), f == null ? null : new BigDecimal(f));
    }
}
