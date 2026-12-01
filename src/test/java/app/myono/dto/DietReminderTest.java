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
        assertThat(today.pastCount()).isEqualTo(2);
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

        DietToday untimed = DietToday.of(plan(null, null), DayOfWeek.TUESDAY, LocalTime.of(22, 16));
        DietReminder today = DietReminder.of(untimed, () -> null);
        assertThat(today.when()).isEqualTo(DietReminder.When.TODAY);
        assertThat(today.meal().name()).isEqualTo("Pasto 1");
        assertThat(untimed.pastCount()).isZero();
    }

    @Test
    @DisplayName("senza pasti né oggi né domani, niente promemoria")
    void nothingToRemind() {
        assertThat(DietReminder.of(new DietToday(List.of()), () -> new DietToday(List.of()))).isNull();
    }
}
