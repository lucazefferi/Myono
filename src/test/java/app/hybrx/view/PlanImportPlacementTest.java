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
    private static final Path NEW = Path.of("src/main/resources/templates/plan/new.html");
    private static final Path BUILDER =
            Path.of("src/main/resources/templates/fragments/plan-builder.html");
    private static final Path CONTROLLER =
            Path.of("src/main/java/app/hybrx/controller/TrainingPlanController.java");
    private static final Path SERVICE =
            Path.of("src/main/java/app/hybrx/service/TrainingPlanService.java");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /**
     * <b>La foto è la terza strada della creazione guidata</b> (mock 07, taglio 4a del 26/09). Stava
     * in una piega della libreria, subito sotto «Crea una nuova scheda» - «Import is the second way to
     * create a schedule, so it sits directly under Create» - e adesso è la terza carta di
     * {@code /plans/new}, con il suo modulo in un pannello fratello di quello della creazione. Che il
     * modulo stia fuori dall'altro, e che il rifiuto torni lì, lo prova la pagina resa in
     * {@code ANewPlanHasThreeWaysTest}; qui resta la garanzia di prima, spostata: la foto crea una
     * scheda nuova, e non sta nel costruttore di una scheda che c'è già.
     *
     * <p>L'altra prova di questa classe teneva la piega chiusa alta quanto «Crea una nuova scheda»
     * ({@code --plan-head-action-height}): la piega non c'è più, e la prova è uscita con lei.
     */
    @Test
    @DisplayName("la foto è una strada per creare una scheda: sta in /plans/new, non nel costruttore")
    void importerIsAWayToCreate() throws IOException {
        String wizard = read(NEW);
        assertThat(wizard)
                .contains("th:action=\"${blocks} ? @{/plans/import/blocks} : @{/plans/import}\"")
                .contains("th:text=\"#{plan.createWizard.how.photo}\"");
        assertThat(wizard.indexOf("th:action=\"${blocks} ? @{/plans/import/blocks} : @{/plans/import}\""))
                .as("dopo la fine del modulo della creazione, non dentro")
                .isGreaterThan(wizard.indexOf("</form>"));
        assertThat(read(LIST)).doesNotContain("/plans/import");
        assertThat(read(BUILDER)).doesNotContain("id=\"magic-fill\"");
    }

    @Test
    @DisplayName("l'import non scrive niente: riempie l'editor di una scheda nuova, e non tocca quella aperta")
    void importOpensANewPlan() throws IOException {
        String controller = read(CONTROLLER);
        String service = read(SERVICE);

        assertThat(controller)
                .contains("@PostMapping(\"/plans/import\")")
                .contains("plans.scannedDraft(userId, scanned.exercises())")
                .contains("redirect.addFlashAttribute(SCANNED_DRAFT, draft);");
        String drafting = service.substring(service.indexOf("public Optional<PlanDraftView> scannedDraft("),
                service.indexOf("public boolean isFull("));
        assertThat(drafting).as("una foto letta non salva niente (19/10)").doesNotContain("plans.save");
    }
}
