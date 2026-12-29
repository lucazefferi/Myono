package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.WorkoutExerciseLogView;
import app.myono.dto.WorkoutExerciseLogView.Change;
import app.myono.dto.WorkoutSessionView;
import app.myono.dto.WorkoutSetLogView;

/**
 * What was changed from the plan, on the card of the exercise (29/12, Davide): not a pill under the name but a hand that writes in
 * the corner, and in its balloon what was there, an arrow, what is there now.
 */
class WhatChangedFromThePlanTest {

    private static WorkoutSetLogView set(String reps, String kg, int rest) {
        return new WorkoutSetLogView(UUID.randomUUID(), "10-15", new BigDecimal("20.00"), (short) 90, reps,
                kg == null ? null : new BigDecimal(kg), (short) rest, false);
    }

    private static WorkoutExerciseLogView curl(boolean added, WorkoutSetLogView... sets) {
        return new WorkoutExerciseLogView(UUID.randomUUID(), "Curl alla macchina", null, added, null, false, List.of(sets));
    }

    private static String card(WorkoutExerciseLogView exercise) {
        WorkoutSessionView workout = new WorkoutSessionView(UUID.randomUUID(), "Braccia", Instant.parse("2026-12-29T17:00:00Z"),
                null, null, null, List.of(exercise), null);
        return new TrackerPages().with(workout).open(workout.id()).page();
    }

    @Test
    @DisplayName("una riga per cambiamento, con le serie che lo hanno; dentro l'intervallo non è un cambiamento")
    void oneLinePerChange() {
        assertThat(curl(false, set("10", "22.5", 90), set("8", "22.50", 90), set("12", "22.5", 60)).changes(Locale.ITALIAN))
                .containsExactly(new Change("plan.field.repsShort", "10-15", "8", "2"),
                        new Change("plan.field.weight", "20", "22,5", null),
                        new Change("plan.field.restShort", "90", "60", "3"));
        assertThat(curl(false, set("8", null, 90), set("12", "20", 90), set("8", null, 90)).changes(Locale.ITALIAN))
                .containsExactly(new Change("plan.field.repsShort", "10-15", "8", "1, 3"),
                        new Change("plan.field.weight", "20", "—", "1, 3"));
        assertThat(curl(false, set("10", "20", 90)).changes(Locale.ITALIAN)).isEmpty();
        assertThat(curl(false, new WorkoutSetLogView(UUID.randomUUID(), "10-15", null, null, "10", new BigDecimal("20"),
                (short) 60, true)).changes(Locale.ITALIAN))
                .as("a load written where the plan asked none is the plan filled in").isEmpty();
    }

    @Test
    @DisplayName("la mano che scrive sta sulla carta al posto della scritta, e il suo fumetto dice prima e dopo")
    void theHandSaysBeforeAndAfter() {
        WorkoutExerciseLogView exercise = curl(false, set("8", "22.5", 90), set("12", "22.5", 90));
        String page = card(exercise);
        String at = "id=\"session-changed-" + exercise.id() + "\"";
        assertThat(page).contains(at).doesNotContain("badge-deviated");
        int start = page.lastIndexOf("<details", page.indexOf(at));
        String hand = page.substring(start, page.indexOf("</details>", start));
        assertThat(hand.substring(0, hand.indexOf('>'))).contains("class=\"explain session-changed\"").doesNotContain("hidden");
        assertThat(hand).contains("viewBox=\"0 0 32 32\"").contains("data-explain-list").contains("10-15 → 8").contains(">serie 1<")
                .contains("20 → 22,5").contains(">tutte le serie<");
        assertThat(page.indexOf(at)).as("outside the summary of the card: the tap must not fold it")
                .isGreaterThan(page.indexOf("</summary>", page.indexOf("id=\"session-exercise-" + exercise.id())));
        assertThat(page).as("a field that saves itself brings the hand back alone")
                .contains("hx-select-oob=\"#session-changed-" + exercise.id() + "\"");
    }

    @Test
    @DisplayName("nascosta finché segue la scheda, assente su un esercizio aggiunto in seduta")
    void nothingChangedNothingSaid() {
        WorkoutExerciseLogView asPlanned = curl(false, set("10", "20", 90));
        String page = card(asPlanned);
        int start = page.lastIndexOf("<details", page.indexOf("id=\"session-changed-"));
        assertThat(page.substring(start, page.indexOf('>', start))).contains("hidden");
        assertThat(card(curl(true, set("8", "25", 90)))).doesNotContain("class=\"explain session-changed\"");
    }
}
