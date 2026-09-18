package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PlanCreateWizardTest {

    private static final Path LIST = Path.of("src/main/resources/templates/plan/list.html");
    private static final Path WIZARD = Path.of("src/main/resources/templates/plan/new.html");
    private static final Path JS = Path.of("src/main/resources/static/js/app.js");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path CONTROLLER =
            Path.of("src/main/java/app/hybrx/controller/TrainingPlanController.java");
    private static final Path SERVICE =
            Path.of("src/main/java/app/hybrx/service/TrainingPlanService.java");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("crea una nuova scheda apre il wizard invece di salvare subito una bozza")
    void libraryStartsTheWizard() throws IOException {
        String list = read(LIST);

        assertThat(list)
                .contains("class=\"plan-new plan-new-link\"")
                .contains("th:href=\"@{/plans/new}\"")
                .doesNotContain("class=\"plan-new-form\"");
    }

    @Test
    @DisplayName("il wizard mantiene quattro step e la barra di avanzamento in alto")
    void wizardHasFourStepsAndTopProgress() throws IOException {
        String html = read(WIZARD);
        int progress = html.indexOf("class=\"plan-create-progress\"");
        int firstStep = html.indexOf("data-plan-create-step=\"1\"");

        assertThat(progress).isGreaterThan(0).isLessThan(firstStep);
        assertThat(html)
                .contains("data-plan-create-step=\"1\"")
                .contains("data-plan-create-step=\"2\"")
                .contains("data-plan-create-step=\"3\"")
                .contains("data-plan-create-step=\"4\"")
                .contains("name=\"name\"")
                .doesNotContain("Cerca esercizio")
                .doesNotContain("Search exercise");
    }

    @Test
    @DisplayName("nel secondo step si possono aggiungere e rimuovere tutti gli esercizi voluti")
    void exerciseStepIsARepeatableList() throws IOException {
        String html = read(WIZARD);
        String script = read(JS);

        assertThat(html)
                .contains("data-plan-create-exercise-list")
                .contains("data-plan-create-exercise-row")
                .contains("data-plan-create-exercise-template")
                .contains("data-plan-create-add-exercise")
                .contains("data-plan-create-remove-exercise")
                .contains("name=\"exerciseName\"")
                .contains("data-plan-create-max-exercises=\"12\"");
        assertThat(script)
                .contains("function addExercise(form)")
                .contains("function removeExercise(form, button)")
                .contains("rows.length >= max");
    }

    @Test
    @DisplayName("serie e note vengono replicate nello stesso ordine degli esercizi")
    void laterStepsMirrorEveryExercise() throws IOException {
        String html = read(WIZARD);
        String script = read(JS);

        assertThat(html)
                .contains("data-plan-create-sets-list")
                .contains("data-plan-create-notes-list")
                .contains("name=\"sets\"")
                .contains("name=\"notes\"");
        assertThat(script)
                .contains("function syncDetailRows(form)")
                .contains("setsRoot.appendChild(buildSetsRow")
                .contains("notesRoot.appendChild(buildNotesRow")
                .contains("input.name = 'sets'")
                .contains("notes.name = 'notes'");
    }

    @Test
    @DisplayName("la barra avanza a quarti e lo script valida ogni passo")
    void progressAndValidationAreProgressive() throws IOException {
        String css = read(CSS);
        String script = read(JS);

        assertThat(css)
                .contains("--plan-create-progress: 25%;")
                .contains("--plan-create-progress: 50%;")
                .contains("--plan-create-progress: 75%;")
                .contains("--plan-create-progress: 100%;")
                .contains(".plan-create-progress::after");
        assertThat(script)
                .contains("[data-plan-create-wizard]")
                .contains("data-plan-create-next")
                .contains("reportValidity");
    }

    @Test
    @DisplayName("il submit finale crea tutti gli esercizi nello stesso salvataggio")
    void finalSubmitCreatesAllExercises() throws IOException {
        String controller = read(CONTROLLER);
        String service = read(SERVICE);

        assertThat(controller)
                .contains("@GetMapping(\"/plans/new\")")
                .contains("@PostMapping(\"/plans/new\")")
                .contains("@RequestParam(\"exerciseName\") List<String> exerciseNames")
                .contains("@RequestParam(\"sets\") List<Integer> sets")
                .contains("plans.createStarted(currentUser.get().id(), name, exerciseNames, sets, notes)");
        assertThat(service)
                .contains("public Optional<UUID> createStarted(")
                .contains("i < exerciseNames.size() && addedExercises < MAX_EXERCISES_PER_PLAN")
                .contains("plan.addExercise(ids.newId(), exerciseName(rawName)")
                .contains("plans.save(plan);");
    }
}
