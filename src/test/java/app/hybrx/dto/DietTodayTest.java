package app.hybrx.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.DietPlanSource;

/**
 * The box above the plan that says what to eat today.
 *
 * <p>Asked for by Davide in the same breath as removing the generator: <i>"elimina tutta la creazione
 * di scheda alimentare, lascia solo la sezione per caricarla o fotografarla ... e aggiungo un box
 * sopra [il] piano alimentare che dice cosa devi mangiare quel giorno, solo per chi carica piano
 * alimentare"</i>.
 *
 * <p>The condition is the feature rather than a guard. With no generator left, a plan on file is a
 * plan a professional wrote — and telling somebody what to eat is a thing only that has any business
 * doing.
 */
class DietTodayTest {

    /**
     * A plan with no weekdays is the same plan every day; the page always passes the athlete's
     * weekday, so these tests pass one too.
     */
    private static final DayOfWeek ANY_DAY = DayOfWeek.WEDNESDAY;

    /**
     * The next meal is the next one by the clock, and only one is marked.
     *
     * <p>At half past eleven, lunch. Not breakfast, which has been and gone, and not dinner, which is
     * further away — the box exists to answer "what am I eating next", and two answers is none.
     */
    @Test
    @DisplayName("the next meal by the clock is the one marked")
    void theNextMealIsMarked() {
        DietToday today = DietToday.of(plan(
                meal("Colazione", "07:30"), meal("Pranzo", "13:00"), meal("Cena", "20:00")),
                ANY_DAY, LocalTime.of(11, 30));

        assertThat(today.meals()).extracting(DietToday.Meal::name)
                .containsExactly("Colazione", "Pranzo", "Cena");
        assertThat(today.meals()).filteredOn(DietToday.Meal::next)
                .extracting(DietToday.Meal::name).containsExactly("Pranzo");
    }

    /**
     * Read by time, not by position.
     *
     * <p>A transcribed sheet is not always in order — a snack written at the bottom of the page can
     * be the three o'clock one. Taking the first row whose time has not passed would point the box at
     * the wrong meal for anybody whose nutritionist wrote the page that way.
     */
    @Test
    @DisplayName("a plan written out of order still points at the right meal")
    void orderOnThePageDoesNotDecide() {
        DietToday today = DietToday.of(plan(
                meal("Cena", "20:00"), meal("Spuntino", "16:00"), meal("Pranzo", "13:00")),
                ANY_DAY, LocalTime.of(14, 0));

        assertThat(today.meals()).filteredOn(DietToday.Meal::next)
                .extracting(DietToday.Meal::name).containsExactly("Spuntino");
    }

    /**
     * Late at night nothing is next.
     *
     * <p>Wrapping round to breakfast would be the box telling somebody to eat it now, at eleven at
     * night. The day is over; the plan is still there to read.
     */
    @Test
    @DisplayName("once the last meal has passed, nothing is marked")
    void afterTheLastMealNothingIsNext() {
        DietToday today = DietToday.of(plan(
                meal("Colazione", "07:30"), meal("Cena", "20:00")),
                ANY_DAY, LocalTime.of(23, 10));

        assertThat(today.meals()).hasSize(2);
        assertThat(today.meals()).noneMatch(DietToday.Meal::next);
    }

    /** A meal a plan gave no hour for is shown where it was written and never called next. */
    @Test
    @DisplayName("a meal with no time is listed but never marked")
    void anUntimedMealIsNeverNext() {
        DietToday today = DietToday.of(plan(
                meal("Spuntino", "a metà mattina"), meal("Pranzo", "13:00")),
                ANY_DAY, LocalTime.of(9, 0));

        assertThat(today.meals().get(0).hasTime()).isTrue();
        assertThat(today.meals().get(0).next())
                .as("\"a metà mattina\" is not a time to compare against")
                .isFalse();
        assertThat(today.meals().get(1).next()).isTrue();
    }

    /** The dishes come as one line, with their amounts, because the plan below has the full list. */
    @Test
    @DisplayName("the dishes are one line, amounts included")
    void theDishesAreOneLine() {
        DietToday today = DietToday.of(plan(meal("Pranzo", "13:00")), ANY_DAY, LocalTime.of(9, 0));

        assertThat(today.meals().get(0).dishes())
                .isEqualTo("Riso basmati 100 g, Tonno al naturale 120 g");
    }


    @Test
    @DisplayName("today contains only meals assigned to the selected weekday")
    void todayStopsAtTheWeekdayBoundary() {
        WrittenDiet weekly = plan(
                meal(DayOfWeek.MONDAY, "Cena", "20:00"),
                meal(DayOfWeek.TUESDAY, "Colazione", "07:30"),
                meal(DayOfWeek.TUESDAY, "Pranzo", "13:00"));

        DietToday monday = DietToday.of(weekly, DayOfWeek.MONDAY, LocalTime.of(18, 0));

        assertThat(monday.meals()).extracting(DietToday.Meal::name)
                .containsExactly("Cena");
    }

    /** No plan, no box. This is the whole of "solo per chi carica piano alimentare". */
    @Test
    @DisplayName("without a plan there is nothing to show")
    void noPlanNoBox() {
        assertThat(DietToday.of(null, ANY_DAY, LocalTime.NOON).isEmpty()).isTrue();
        assertThat(DietToday.of(
                new WrittenDiet(Instant.now(), null, null, null, null, List.of(), null,
                        DietPlanSource.SCANNED), ANY_DAY, LocalTime.NOON).isEmpty())
                .isTrue();
    }

    /** And the page draws it only under that condition, rather than an empty card. */
    @Test
    @DisplayName("the page hides the box when there is no plan")
    void thePageAsksBeforeDrawing() throws IOException {
        assertThat(Files.readString(
                        Path.of("src/main/resources/templates/diet/index.html"),
                        StandardCharsets.UTF_8))
                .contains("th:if=\"${dietToday != null and !dietToday.isEmpty()}\"");
    }

    // ---------- fixtures ----------

    private static WrittenDiet plan(WrittenDiet.Meal... meals) {
        return new WrittenDiet(Instant.now(), 2400, (short) 140, (short) 280, (short) 70,
                List.of(meals), "Nota del nutrizionista.", DietPlanSource.SCANNED);
    }

    private static WrittenDiet.Meal meal(String name, String at) {
        return meal(null, name, at);
    }

    private static WrittenDiet.Meal meal(DayOfWeek day, String name, String at) {
        return new WrittenDiet.Meal(day, name, at, List.of(
                new WrittenDiet.Dish("Riso basmati", "100 g"),
                new WrittenDiet.Dish("Tonno al naturale", "120 g")), 700, null);
    }
}
