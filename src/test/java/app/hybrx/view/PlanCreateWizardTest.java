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
    /* I due passi che possono arrivare gia' compilati vivono in un frammento: la pagina li include
       vuoti, una proposta di Hybrx li rimpiazza pieni. Vedi PlanFromHybrxTest. */
    private static final Path STEPS =
            Path.of("src/main/resources/templates/fragments/plan-create.html");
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

    /**
     * Tre passi: come la vuoi fare, il nome, la scheda. Il primo e' nuovo - fino a qui la strada era
     * una sola - e gli altri due sono quelli di prima, spostati di uno.
     */
    @Test
    @DisplayName("il wizard ha scelta, nome ed esercizi")
    void theWizardHasThreeSteps() throws IOException {
        assertThat(read(WIZARD))
                .contains("data-plan-create-step=\"1\"")
                .doesNotContain("data-plan-create-step=\"2\"");
        assertThat(read(STEPS))
                .contains("data-plan-create-step=\"2\"")
                .contains("data-plan-create-step=\"3\"")
                .doesNotContain("data-plan-create-step=\"4\"");
    }

    @Test
    @DisplayName("la progress bar riusa quella di aggiungi esercizio")
    void progressUsesTheExistingAddExerciseComponent() throws IOException {
        String html = read(WIZARD);
        String css = read(CSS);

        assertThat(html)
                .contains("class=\"plan-add-progress plan-create-progress\"")
                .contains("class=\"plan-add-progress-dot\"");
        // Un valore per tappa, e tre tappe: la barra dice "a che punto sono", quindi il numero di
        // valori e quello dei passi sono la stessa cosa e non due cose da tenere in pari a mano.
        assertThat(css)
                .contains(".plan-create-progress.plan-add-progress")
                .contains("--plan-add-progress: 33%;")
                .contains("--plan-add-progress: 66%;")
                .contains("--plan-add-progress: 100%;")
                .doesNotContain(".plan-create-progress::before");
    }

    @Test
    @DisplayName("ogni esercizio e' una card espandibile con nome e numero serie nel sommario")
    void exercisesAreFoldableCards() throws IOException {
        String html = read(STEPS);
        String script = read(JS);

        assertThat(html)
                .contains("<details class=\"plan-create-exercise-card\"")
                .contains("<summary class=\"plan-create-exercise-summary\">")
                .contains("data-plan-create-summary-name")
                .contains("data-plan-create-summary-sets");
        assertThat(script)
                .contains("exercise.addEventListener('toggle'")
                .contains("other.open = false")
                .contains("updateSummary(form, exercise)");
    }

    @Test
    @DisplayName("nome note kg e recupero restano nello stesso esercizio")
    void exerciseCardContainsWholeConfiguration() throws IOException {
        String html = read(STEPS);

        // I nomi li compone il ciclo, perche' gli esercizi possono essere quelli che Hybrx propone
        // e non piu' uno solo. Che poi escano davvero come exercises[0].sets[0].reps lo verifica
        // PlanFromHybrxTest, rendendo: una stringa concatenata storta si vede solo disegnandola.
        assertThat(html)
                .contains("'exercises[' + ${exRow.index} + '].name'")
                .contains("'exercises[' + ${exRow.index} + '].notes'")
                .as("il prefisso di una serie lo compone la riga, i tre campi lo completano")
                .contains("'exercises[' + ${exRow.index} + '].sets['")
                .contains("+ ${setRow.index} + '].'")
                .contains("${prefix} + 'reps'")
                .contains("${prefix} + 'weightKg'")
                .contains("${prefix} + 'restSeconds'")
                .contains("data-plan-create-add-set")
                .contains("data-plan-create-add-exercise");
    }

    @Test
    @DisplayName("le serie non hanno una colonna numero")
    void setRowsHaveNoNumberColumn() throws IOException {
        String html = read(STEPS);
        String script = read(JS);
        String css = read(CSS);

        assertThat(html).doesNotContain("plan-create-set-number");
        assertThat(script).doesNotContain("data-plan-create-set-number");
        assertThat(css).doesNotContain(".plan-create-set-number");
    }

    @Test
    @DisplayName("la X delle serie e' la stessa X del menu laterale")
    void removeSetUsesTheSharedPlainX() throws IOException {
        String html = read(STEPS);

        assertThat(html)
                .contains("class=\"orb-x plan-create-remove-set\"")
                .contains("class=\"orb-x-mark\" aria-hidden=\"true\">×</span>");
    }

    @Test
    @DisplayName("rimuovi esercizio usa lo stile elimina dell'ultima sessione senza icona cestino")
    void removeExerciseUsesDashboardDeleteStyleWithoutTrashIcon() throws IOException {
        String html = read(STEPS);
        String css = read(CSS);

        assertThat(html)
                .contains("class=\"badge-delete plan-create-remove-exercise\"")
                .doesNotContain("icon('trash')")
                .doesNotContain("icon(\"trash\")");
        assertThat(css)
                .contains("button.plan-create-remove-exercise.badge-delete")
                .contains("width: 100%;");
    }

    /**
     * I tre campi di una serie stanno in fila, con l'etichetta sopra e la pastiglia sotto.
     *
     * <p><b>Chiesto così</b>, con una schermata: <i>"quando sto inserendo gli esercizi le input
     * devono essere allineate in questo modo"</i>. Prima l'etichetta stava <em>dentro</em> alla
     * pastiglia come suffisso, ed è per quello che i tre campi non ci stavano in fila: su una
     * colonna da 390 restavano ottantotto pixel a pastiglia e quaranta se li prendeva l'etichetta,
     * quindi le ripetizioni si prendevano una riga tutta loro e carico e recupero stavano sotto.
     *
     * <p>La prova guarda la <b>proprietà</b> e non i nomi vecchi: tre colonne uguali, la pastiglia
     * arrotondata come ogni altro campo dell'applicazione, e nessun residuo del suffisso interno —
     * che è la cosa che verrebbe rimessa per prima da chi non sa perché se n'è andato.
     */
    @Test
    @DisplayName("tre campi in fila, etichetta sopra, e niente piu' suffisso dentro la pastiglia")
    void theThreeSetFieldsSitInOneRowWithTheirLabelAbove() throws IOException {
        String html = read(STEPS);
        String css = read(CSS);

        assertThat(html)
                .contains("class=\"plan-create-set-field\"")
                .as("l'etichetta e' quella delle altre carte, sopra al campo")
                .contains("<span class=\"plan-field-label\" th:text=\"#{plan.field.rest}\"");

        // La regola e' passata sui campi, perche' la riga adesso porta anche la sua testa - il
        // numero della serie e la crocetta - come una serie di una scheda salvata.
        int regola = css.indexOf(".plan-create-set-fields {");
        assertThat(regola).isGreaterThan(0);
        String colonne = css.substring(regola, css.indexOf('}', regola));
        assertThat(colonne.split("minmax\\(0,", -1).length - 1)
                .as("tre colonne, e nessuna che si allarghi oltre il suo contenuto")
                .isEqualTo(3);
        assertThat(css)
                .contains(".plan-create-set-field input {")
                .contains("border-radius: 999px;");

        // I commenti si tolgono: quello sopra la regola SPIEGA che il suffisso stava dentro, quindi
        // lo nomina. E' la trappola scritta in CLAUDE.md, e morde sulle verifiche di assenza.
        assertThat(css.replaceAll("(?s)/\\*.*?\\*/", ""))
                .as("il suffisso dentro la pastiglia non c'e' piu'")
                .doesNotContain("plan-create-set-unit");
    }

    @Test
    @DisplayName("il backend riceve il form annidato dell'editor")
    void finalSubmitUsesNestedPlanForm() throws IOException {
        String controller = read(CONTROLLER);
        String service = read(SERVICE);

        assertThat(controller)
                .contains("@ModelAttribute PlanSaveForm form")
                .contains("plans.createStarted(currentUser.get().id(), form)");
        assertThat(service)
                .as("le ripetizioni si salvano: sono la meta' utile di una proposta di Hybrx")
                .contains("clean(set.getReps(), null, 20)")
                .contains("decimalOrNull(set.getWeightKg())")
                .contains("shortOrNull(set.getRestSeconds())")
                .contains("clean(row.getNotes(), null, 300)");
    }
}
