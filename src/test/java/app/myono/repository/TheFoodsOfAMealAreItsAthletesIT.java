package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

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
import app.myono.dto.MealItem;

/**
 * Gli alimenti di un pasto (V198, 03/11), sul PostgreSQL vero: si leggono in una query per tutti i pasti della pagina,
 * solo dell'atleta e nel loro ordine; una correzione li sostituisce; il pasto di un altro atleta non ne riceve; e se ne
 * vanno con il pasto.
 */
@SpringBootTest
@RequiresDocker
class TheFoodsOfAMealAreItsAthletesIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private NutritionItemRepository items;

    private static final MealItem PASTA = new MealItem("Tagliatelle fresche cotte", "250 g", 400, 72, 14, 5);
    private static final MealItem CARROTS = new MealItem("Carote condite", "150 g", 130, 23, 2, 4);
    private static final MealItem BREAD = new MealItem("Pane", null, 120, 24, 4, 1);

    @Test
    @DisplayName("una query per i pasti della pagina: gli alimenti di ognuno, nel loro ordine, solo dell'atleta")
    void readForThePage() {
        jdbc.update("DELETE FROM users");
        UUID athlete = app.myono.ItUsers.insert(jdbc, "eats");
        UUID other = app.myono.ItUsers.insert(jdbc, "other");
        UUID lunch = meal(athlete);
        UUID snack = meal(athlete);
        UUID bare = meal(athlete);
        UUID theirs = meal(other);
        items.replace(athlete, lunch, List.of(PASTA, CARROTS));
        items.replace(athlete, snack, List.of(BREAD));
        items.replace(other, theirs, List.of(CARROTS));

        var found = items.of(athlete, List.of(lunch, snack, bare, theirs));

        assertThat(found.get(lunch)).containsExactly(PASTA, CARROTS);
        assertThat(found.get(snack)).containsExactly(BREAD);
        assertThat(found).as("un pasto senza alimenti non c'e', e quello di un altro nemmeno")
                .doesNotContainKeys(bare, theirs);
        assertThat(items.of(athlete, List.of())).isEmpty();
    }

    @Test
    @DisplayName("una correzione sostituisce gli alimenti; il pasto di un altro non ne riceve; se ne vanno col pasto")
    void replacedNeverLentAndGoneWithTheMeal() {
        jdbc.update("DELETE FROM users");
        UUID athlete = app.myono.ItUsers.insert(jdbc, "eats");
        UUID other = app.myono.ItUsers.insert(jdbc, "other");
        UUID lunch = meal(athlete);
        UUID theirs = meal(other);

        items.replace(athlete, lunch, List.of(PASTA, CARROTS));
        items.replace(athlete, lunch, List.of(BREAD));
        assertThat(items.of(athlete, List.of(lunch)).get(lunch)).containsExactly(BREAD);

        items.replace(athlete, theirs, List.of(PASTA));
        assertThat(count(theirs)).as("l'id del pasto di un altro atleta non scrive niente").isZero();

        items.replace(athlete, lunch, List.of());
        assertThat(count(lunch)).as("una correzione senza alimenti li toglie").isZero();

        items.replace(athlete, lunch, List.of(PASTA));
        jdbc.update("DELETE FROM nutrition_entries WHERE id = ?", lunch);
        assertThat(count(lunch)).as("ON DELETE CASCADE dal pasto").isZero();
    }

    private int count(UUID entry) {
        return jdbc.queryForObject("SELECT count(*) FROM nutrition_entry_items WHERE entry_id = ?", Integer.class, entry);
    }

    private UUID meal(UUID athlete) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO nutrition_entries (id, user_id, logged_on, description, kcal, source)
                VALUES (?, ?, ?, 'pasto', 500, 'TEXT')
                """, id, athlete, LocalDate.of(2026, 11, 3));
        return id;
    }
}
