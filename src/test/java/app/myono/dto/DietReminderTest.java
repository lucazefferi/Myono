package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Il promemoria del piano c'è sempre, con un piano che ha dei pasti</b> (Luca, 01/12 alle 22:16, con il box senza
 * promemoria: <i>«Manca anche il reminder dei pasti previsti da piano nutrizionale»</i>). Prima c'era solo il pasto segnato
 * «Adesso», e dopo l'ultimo pasto del giorno - o con un piano senza orari - la carta spariva.
 */
class DietReminderTest {

    private static WrittenDiet plan(String... times) {
        List<WrittenDiet.Meal> meals = new java.util.ArrayList<>();
        int i = 0;
        for (String at : times) {
            meals.add(new WrittenDiet.Meal(null, "Pasto " + (++i), at, List.of(new WrittenDiet.Dish("riso", "100 g")), 500, null));
        }
        return new WrittenDiet(null, 2000, null, null, null, meals, null, null);
    }

    @Test
    @DisplayName("a metà giornata il prossimo di oggi; i pasti con l'ora alle spalle sono passati")
    void theNextOne() {
        DietToday today = DietToday.of(plan("08:00", "13:00", "20:00"), DayOfWeek.TUESDAY, LocalTime.of(15, 0));
        DietReminder reminder = DietReminder.of(today, () -> null);

        assertThat(reminder.when()).isEqualTo(DietReminder.When.NEXT);
        assertThat(reminder.meal().name()).isEqualTo("Pasto 3");
        assertThat(reminder.day()).as("the card opens today's list").isSameAs(today);
        assertThat(today.meals()).filteredOn(DietToday.Meal::past).hasSize(2);
        assertThat(today.meals()).extracting(DietToday.Meal::past).containsExactly(true, true, false);
    }

    @Test
    @DisplayName("dopo l'ultimo pasto il primo di domani, e un piano senza orari il primo di oggi")
    void afterTheLastAndWithoutTimes() {
        WrittenDiet timed = plan("08:00", "13:00");
        DietToday evening = DietToday.of(timed, DayOfWeek.TUESDAY, LocalTime.of(22, 16));
        DietReminder tomorrow = DietReminder.of(evening, () -> DietToday.of(timed, DayOfWeek.WEDNESDAY, LocalTime.MIN));
        assertThat(tomorrow.when()).isEqualTo(DietReminder.When.TOMORROW);
        assertThat(tomorrow.meal().name()).isEqualTo("Pasto 1");
        assertThat(tomorrow.when().eyebrow()).isEqualTo("nutrition.plan.tomorrow");
        assertThat(tomorrow.day()).as("the card opens tomorrow's list").isNotSameAs(evening);
        assertThat(tomorrow.day().meals()).extracting(DietToday.Meal::past).containsOnly(false);
        assertThat(tomorrow.when().dayTitle()).as("«Il tuo piano di domani» over its list").isEqualTo("nutrition.plan.day.tomorrow");

        DietToday untimed = DietToday.of(plan(null, null), DayOfWeek.TUESDAY, LocalTime.of(22, 16));
        DietReminder today = DietReminder.of(untimed, () -> null);
        assertThat(today.when()).isEqualTo(DietReminder.When.TODAY);
        assertThat(today.when().dayTitle()).isEqualTo("nutrition.plan.day.today");
        assertThat(today.meal().name()).isEqualTo("Pasto 1");
        assertThat(untimed.meals()).filteredOn(DietToday.Meal::past).isEmpty();
    }

    /** Review of 10/12: a plan from Monday to Friday left Friday evening with no way to today's plan from the Home. */
    @Test
    @DisplayName("dopo l'ultimo pasto e niente domani, l'ultimo di oggi: il piano del giorno si apre ancora")
    void afterTheLastWithNothingTomorrow() {
        DietToday evening = DietToday.of(plan("08:00", "13:00", "20:00"), DayOfWeek.FRIDAY, LocalTime.of(22, 0));
        DietReminder reminder = DietReminder.of(evening, () -> new DietToday(List.of()));

        assertThat(reminder).isNotNull();
        assertThat(reminder.when()).isEqualTo(DietReminder.When.TODAY);
        assertThat(reminder.meal().name()).isEqualTo("Pasto 3");
        assertThat(reminder.day()).isSameAs(evening);
    }

    @Test
    @DisplayName("senza pasti né oggi né domani, niente promemoria")
    void nothingToRemind() {
        assertThat(DietReminder.of(new DietToday(List.of()), () -> new DietToday(List.of()))).isNull();
    }

    private static WrittenDiet named(String... names) {
        List<WrittenDiet.Meal> meals = new java.util.ArrayList<>();
        for (String name : names) {
            meals.add(new WrittenDiet.Meal(null, name, null, List.of(new WrittenDiet.Dish("riso", "100 g")), null, null));
        }
        return new WrittenDiet(null, 2000, null, null, null, meals, null, null);
    }

    /**
     * Un piano senza orari scorre con le fasce dei nomi (Luca, 01/12, con «Oggi dal piano · Colazione» alle 23:28: <i>«deve
     * essere scorrevole in base all'ora, da mezzanotte colazione, dalle 9 spuntino, dalle 12 pranzo, dalle 15 merenda, dalle 19
     * cena»</i>): il pasto di adesso è quello la cui fascia è cominciata per ultima, e quelli prima sono passati.
     */
    @Test
    @DisplayName("un piano senza orari scorre con le fasce: colazione da mezzanotte, spuntino dalle 9, pranzo, merenda, cena dalle 19")
    void theWindowsOfTheNames() {
        WrittenDiet plan = named("Colazione", "Spuntino", "Pranzo", "Merenda", "Cena");
        record At(LocalTime now, String meal, long past) {
        }
        for (At at : List.of(new At(LocalTime.of(0, 30), "Colazione", 0), new At(LocalTime.of(9, 0), "Spuntino", 1),
                new At(LocalTime.of(12, 30), "Pranzo", 2), new At(LocalTime.of(16, 0), "Merenda", 3),
                new At(LocalTime.of(23, 28), "Cena", 4))) {
            DietToday today = DietToday.of(plan, DayOfWeek.TUESDAY, at.now());
            DietReminder reminder = DietReminder.of(today, () -> null);
            assertThat(reminder.meal().name()).as("alle %s", at.now()).isEqualTo(at.meal());
            assertThat(reminder.when()).isEqualTo(DietReminder.When.TODAY);
            assertThat(today.meals()).filteredOn(DietToday.Meal::past).as("alle %s", at.now()).hasSize((int) at.past());
            assertThat(today.untimed()).isFalse();
        }
        assertThat(DietToday.windowOf("Spuntino serale")).as("dopo cena").isEqualTo(LocalTime.of(21, 0));
        assertThat(DietToday.windowOf("Pre-nanna")).as("un nome che le fasce non conoscono").isNull();
    }
}
