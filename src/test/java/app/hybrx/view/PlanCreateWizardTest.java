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
    @DisplayName("crea una nuova scheda apre il wizard")
    void libraryStartsTheWizard() throws IOException {
        assertThat(read(LIST))
                .contains("class=\"plan-new plan-new-link\"")
                .contains("th:href=\"@{/plans/new}\"");
    }

    @Test
    @DisplayName("il wizard ha solo nome ed esercizi con avanzamento in alto")
    void wizardHasTwoStepsOnly() throws IOException {
        String html = read(WIZARD);
        int progress = html.indexOf("class=\"plan-create-progress\"");
        int firstStep = html.indexOf("data-plan-create-step=\"1\"");

        assertThat(progress).isGreaterThan(0).isLessThan(firstStep);
        assertThat(html)
                .contains("data-plan-create-step=\"1\"")
                .contains("data-plan-create-step=\"2\"")
                .doesNotContain("data-plan-create-step=\"3\"")
                .doesNotContain("data-plan-create-step=\"4\"")
                .contains("name=\"name\"");
    }

    @Test
    @DisplayName("nome note e serie stanno nello stesso step esercizi")
    void exercisesContainTheirWholeConfiguration() throws IOException {
        String html = read(WIZARD);

        assertThat(html)
                .contains("data-plan-create-exercise-row")
                .contains("name=\"exercises[0].name\"")
                .contains("name=\"exercises[0].notes\"")
                .contains("name=\"exercises[0].sets[0].weightKg\"")
                .contains("name=\"exercises[0].sets[0].restSeconds\"")
                .contains("data-plan-create-add-set")
                .contains("data-plan-create-add-exercise")
                .contains("data-plan-create-remove-exercise");
    }

    @Test
    @DisplayName("ogni serie puo' avere kg e recupero diversi")
    void setsAreIndividuallyConfigured() throws IOException {
        String html = read(WIZARD);
        String script = read(JS);

        assertThat(html)
                .contains("min=\"0\" max=\"1000\" step=\"0.5\"")
                .contains("min=\"0\" max=\"3600\" step=\"1\"")
                .contains("data-plan-create-set-template")
                .contains("data-plan-create-remove-set");
        assertThat(script)
                .contains("function addSet(form, button)")
                .contains("function removeSet(form, button)")
                .contains("].sets[' + setIndex + '].weightKg")
                .contains("].sets[' + setIndex + '].restSeconds");
    }

    @Test
    @DisplayName("il numero serie resta tipograficamente secondario e gli input sono pillole")
    void setNumberIsQuietAndInputsStayRounded() throws IOException {
        String css = read(CSS);

        assertThat(css)
                .contains(".plan-create-set-number {")
                .contains("font-size: 11.5px;")
                .contains("color: var(--mut2);")
                .contains(".plan-create-set-field input {")
                .contains("border-radius: 999px;");
    }

    @Test
    @DisplayName("la progress bar avanza da meta' a completa")
    void progressHasOnlyTwoStates() throws IOException {
        String css = read(CSS);

        assertThat(css)
                .contains("grid-template-columns: repeat(2")
                .contains("data-step=\"1\"] .plan-create-progress { --plan-create-progress: 50%; }")
                .contains("data-step=\"2\"] .plan-create-progress { --plan-create-progress: 100%; }")
                .doesNotContain("data-step=\"3\"] .plan-create-progress");
    }

    @Test
    @DisplayName("il backend riceve lo stesso form annidato dell'editor")
    void finalSubmitUsesNestedPlanForm() throws IOException {
        String controller = read(CONTROLLER);
        String service = read(SERVICE);

        assertThat(controller)
                .contains("@PostMapping(\"/plans/new\")")
                .contains("@ModelAttribute PlanSaveForm form")
                .contains("plans.createStarted(currentUser.get().id(), form)");
        assertThat(service)
                .contains("public Optional<UUID> createStarted(UUID userId, PlanSaveForm form)")
                .contains("decimalOrNull(set.getWeightKg())")
                .contains("shortOrNull(set.getRestSeconds())")
                .contains("clean(row.getNotes(), null, 300)")
                .contains("plans.save(plan);");
    }
}
