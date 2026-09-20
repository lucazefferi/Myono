package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.TrainingPlan;
import app.hybrx.model.TrainingPlanExercise;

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
    @DisplayName("the page offers a drag handle instead of the two move arrows")
    void theDragHandleIsThere() throws IOException {
        String builder = Files.readString(
                Path.of("src/main/resources/templates/fragments/plan-builder.html"),
                StandardCharsets.UTF_8);
        String js = Files.readString(
                Path.of("src/main/resources/static/js/app.js"),
                StandardCharsets.UTF_8);

        assertThat(builder)
                .contains("data-plan-drag-handle")
                /*
                  E' la maniglia della libreria, non una sua: "usa il simbolo presente di fianco a
                  esegui scheda per spostare gli elementi". Stesso segno e stesso gesto in tutti e
                  due i posti dove si riordina qualcosa, quindi qui si verifica proprio quella
                  classe - un disegno suo sarebbe un secondo vocabolario per la stessa azione.
                */
                .containsPattern("class=\"[^\"]*\\bplan-grip\\b[^\"]*\"")
                /*
                  La classe dentro all'attributo, non l'attributo intero: la crocetta adesso porta
                  anche delta-x e orb-x - "tutte le X sono solo una X" - e un confronto sull'attributo
                  esatto falliva su un bottone che c'e' ancora ed e' anche piu' curato di prima.
                  Con i confini di parola, perche' un contains secco su un nome trova anche i nomi
                  piu' lunghi che lo contengono: e' la trappola che questo repository ha gia' pagato.
                */
                .containsPattern("class=\"[^\"]*\\bplan-exercise-remove\\b[^\"]*\"")
                .doesNotContain("data-plan-draft-move=\"up\"")
                .doesNotContain("data-plan-draft-move=\"down\"");

        assertThat(js)
                .contains("startExerciseDrag(event, handle)")
                .contains("document.addEventListener('pointermove', moveExerciseDrag, true)")
                .contains("markDirty();");

        int declaration = js.indexOf("function moveExerciseDrag(event)");
        int binding = js.indexOf("document.addEventListener('pointermove', moveExerciseDrag, true)");
        assertThat(declaration)
                .as("the drag listener must be bound only after its function exists in the same module")
                .isGreaterThan(0)
                .isLessThan(binding);

        // The old endpoint remains as a backwards-compatible server operation even though the
        // enhanced builder now stages exact order and saves it in one snapshot.
        assertThat(Files.readString(
                        Path.of("src/main/java/app/hybrx/controller/TrainingPlanController.java"),
                        StandardCharsets.UTF_8))
                .contains("@PostMapping(\"/plans/{planId}/exercises/{exerciseId}/move\")");
    }
}
