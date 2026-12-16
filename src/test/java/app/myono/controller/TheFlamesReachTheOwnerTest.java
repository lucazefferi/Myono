package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.ActivitySummary;
import app.myono.dto.LastSessionCard;
import app.myono.dto.TrainingDay;
import app.myono.dto.WorkoutFires;
import app.myono.dto.WorkoutRating;
import app.myono.model.SportType;

/**
 * The flames on the athlete's own workouts, on the home (14/12): who gave them under today's workout, the count on the
 * small card of the day before. Read only: there is no form, the flame is the followers' to give.
 */
class TheFlamesReachTheOwnerTest {

    private static LastSessionCard run(String at) {
        return new LastSessionCard(new ActivitySummary(UUID.randomUUID(), Instant.parse(at), SportType.RUNNING.id(), null,
                1800, 6000.0, null, null, null, null, null, null, null, "FIT_UPLOAD", null, null, null, null),
                null, WorkoutRating.none(), null);
    }

    @Test
    @DisplayName("sotto l'allenamento chi le ha date, «Anna e altri 2»; senza flame la fiamma grigia, senza numero")
    void underTodaysWorkout() {
        String given = TheGymCardAlwaysHasFourTilesTest.render(
                run("2026-12-14T07:00:00Z").withFires(new WorkoutFires(3, false, List.of("Anna", "Luca"))));
        String none = TheGymCardAlwaysHasFourTilesTest.render(run("2026-12-14T07:00:00Z"));

        assertThat(given).contains("follow-fire is-seen").contains("Anna e altri 2").contains("3 flame")
                .doesNotContain("/fiamma");
        assertThat(given).doesNotContain("is-zero");
        assertThat(none).as("16/12: «Rossa solo se qualcuno ha messo flame altrimenti grigia»")
                .contains("follow-fire is-seen is-zero").contains("aria-label=\"nessun flame\"").doesNotContain("/fiamma");
    }

    @Test
    @DisplayName("sulla carta piccola del giorno prima il numero")
    void onTheDayBefore() {
        LastSessionCard today = run("2026-12-14T07:00:00Z");
        LastSessionCard yesterday = run("2026-12-13T07:00:00Z").withFires(new WorkoutFires(1, false, List.of("Anna")));
        String card = TheGymCardAlwaysHasFourTilesTest.renderCard(List.of(
                new TrainingDay(LocalDate.of(2026, 12, 14), List.of(today), List.of()),
                new TrainingDay(LocalDate.of(2026, 12, 13), List.of(yesterday), List.of())));

        assertThat(card).contains("last-session-mini-fire\"").contains("aria-label=\"1 flame\"")
                .as("oggi, senza flame: grigia").contains("follow-fire is-seen is-zero");
    }
}
