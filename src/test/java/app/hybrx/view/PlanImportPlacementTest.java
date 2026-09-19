package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PlanImportPlacementTest {

    private static final Path LIST = Path.of("src/main/resources/templates/plan/list.html");
    private static final Path BUILDER =
            Path.of("src/main/resources/templates/fragments/plan-builder.html");
    private static final Path CONTROLLER =
            Path.of("src/main/java/app/hybrx/controller/TrainingPlanController.java");
    private static final Path SERVICE =
            Path.of("src/main/java/app/hybrx/service/TrainingPlanService.java");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("importa una scheda sta subito sotto crea una nuova scheda")
    void importerLivesUnderCreate() throws IOException {
        String list = read(LIST);
        int create = list.indexOf("class=\"plan-new plan-new-link\"");
        int importer = list.indexOf("id=\"plan-import\"");
        int cards = list.indexOf("id=\"schede\"");

        assertThat(create).isGreaterThan(0);
        assertThat(importer).isGreaterThan(create).isLessThan(cards);
        assertThat(list)
                .contains("th:action=\"@{/plans/import}\"")
                .contains("th:text=\"#{plan.scan.heading}\"");
        assertThat(read(BUILDER)).doesNotContain("id=\"magic-fill\"");
    }

    @Test
    @DisplayName("da chiuso importa una scheda e' alto quanto crea una nuova scheda")
    void importerAndCreateHaveTheSameClosedHeight() throws IOException {
        String css = read(CSS);

        assertThat(css)
                .contains("--plan-head-action-height: 54px;")
                .contains("min-height: var(--plan-head-action-height);")
                .contains(".plan-import:not([open]) {")
                .contains("height: var(--plan-head-action-height);")
                .contains(".plan-import[open] { padding-bottom: 14px; }");
    }

    @Test
    @DisplayName("l'import crea una nuova scheda invece di aggiungere a quella aperta")
    void importCreatesANewPlan() throws IOException {
        String controller = read(CONTROLLER);
        String service = read(SERVICE);

        assertThat(controller)
                .contains("@PostMapping(\"/plans/import\")")
                .contains("plans.createScanned(userId, scanned.exercises())");
        assertThat(service)
                .contains("public Optional<UUID> createScanned(UUID userId, List<ScannedExercise> scanned)")
                .contains("TrainingPlan plan = new TrainingPlan(ids.newId(), userId, \"Scheda\")")
                .contains("plans.save(plan);");
    }
}
