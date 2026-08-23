package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.koraei.model.TrainingPlan;
import app.koraei.model.TrainingPlanExercise;

/**
 * The order of a schedule is part of the schedule.
 *
 * <p>"Se aggiungo un esercizio nuovo ora va automaticamente in fondo, e esercizi che erano alla fine
 * vengono fagocitati a metà scheda: la progressione nelle schede è importante."
 *
 * <p>Appending is right — the bottom is where somebody is writing — and what was missing is the way
 * to carry it to where it belongs. One place at a time, up or down, because that is what a thumb
 * presses and because no invented position can arrive from a form that only sends a direction.
 */
class ExerciseOrderTest {

    private static TrainingPlan planWith(String... names) {
        TrainingPlan plan = new TrainingPlan(UUID.randomUUID(), UUID.randomUUID(), "Push");
        for (String name : names) {
            plan.addExercise(UUID.randomUUID(), name, null);
        }
        return plan;
    }

    private static List<String> order(TrainingPlan plan) {
        return plan.getExercises().stream().map(TrainingPlanExercise::getName).toList();
    }

    @Test
    @DisplayName("an exercise moves one place, and the two positions swap with it")
    void itMovesOnePlace() {
        TrainingPlan plan = planWith("Riscaldamento", "Panca", "Croci");
        UUID croci = plan.getExercises().get(2).getId();

        assertThat(plan.moveExercise(croci, true)).isTrue();
        assertThat(order(plan)).containsExactly("Riscaldamento", "Croci", "Panca");

        // Le posizioni scritte seguono la lista: e' quello che fa sopravvivere lo spostamento a un
        // ricaricamento, dove l'ordine viene dal database e non dalla memoria.
        assertThat(plan.getExercises().stream().map(TrainingPlanExercise::getPosition).toList())
                .as("still one number each, still increasing")
                .isSorted();

        assertThat(plan.moveExercise(croci, false)).isTrue();
        assertThat(order(plan)).containsExactly("Riscaldamento", "Panca", "Croci");
    }

    @Test
    @DisplayName("at either end nothing happens, and it is not an error")
    void theEndsAreNotErrors() {
        TrainingPlan plan = planWith("Riscaldamento", "Panca");

        assertThat(plan.moveExercise(plan.getExercises().get(0).getId(), true)).isFalse();
        assertThat(plan.moveExercise(plan.getExercises().get(1).getId(), false)).isFalse();
        assertThat(order(plan)).containsExactly("Riscaldamento", "Panca");

        // Un id che non e' di questa scheda non si trova: e' lo stesso controllo di proprieta' che
        // vale per cancellare un esercizio.
        assertThat(plan.moveExercise(UUID.randomUUID(), true)).isFalse();
    }

    @Test
    @DisplayName("the page offers up and down, and hides the one with nowhere to go")
    void theButtonsAreThere() throws IOException {
        String builder = Files.readString(
                Path.of("src/main/resources/templates/fragments/plan-builder.html"),
                StandardCharsets.UTF_8);

        assertThat(builder)
                .contains("th:if=\"${!ex.first}\"")
                .contains("th:if=\"${!ex.last}\"")
                .contains("<input type=\"hidden\" name=\"direction\" value=\"up\">")
                .contains("<input type=\"hidden\" name=\"direction\" value=\"down\">");
        assertThat(builder)
                .as("and not at all on a schedule with one exercise, where there is no order to fix")
                .contains("th:if=\"${plan.exercises().size() > 1}\"");

        assertThat(Files.readString(
                        Path.of("src/main/java/app/koraei/controller/TrainingPlanController.java"),
                        StandardCharsets.UTF_8))
                .as("the direction is a word, never a position, so nothing off a form can name a "
                        + "place in somebody's schedule")
                .contains("@PostMapping(\"/plans/{planId}/exercises/{exerciseId}/move\")")
                .contains("\"up\".equals(direction)");
    }
}
