package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il modulo «aggiungi esercizio» di una scheda che esiste gia'.
 *
 * <p>Era una procedura a tre passi tutta sua - nome, "quante serie?", note - e questa prova ne
 * teneva fermi i passi e la barra di avanzamento. Adesso e' <b>lo stesso modulo della creazione
 * guidata</b>: un esercizio si scrive tutto in una volta, con le sue serie dentro. Quello che va
 * tenuto fermo quindi non e' piu' la procedura, e' che i due moduli restino uno solo - stesse
 * classi, stesso frammento per i campi di una serie - e che le serie viaggino insieme al nome.
 */
class PlanAddExerciseTest {

    private static final Path BUILDER =
            Path.of("src/main/resources/templates/fragments/plan-builder.html");
    private static final Path JS = Path.of("src/main/resources/static/js/app.js");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path CONTROLLER =
            Path.of("src/main/java/app/hybrx/controller/TrainingPlanController.java");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /**
     * Solo il modulo, dal suo tag alla sua chiusura.
     *
     * <p>Le prove che dicono «questo NON c'e'» vanno ristrette alla cosa di cui parlano: cercare
     * {@code name="sets"} in tutta la pagina lo trova nell'editor di una serie gia' scritta, che
     * con questo modulo non c'entra niente.
     */
    /** I campi di una serie, che stanno nel frammento condiviso e non dentro al modulo. */
    private static String setFields(String markup) {
        int start = markup.indexOf("th:fragment=\"addSetFields\"");
        assertThat(start).isGreaterThan(0);
        return markup.substring(start);
    }

    private static String addForm(String markup) {
        int start = markup.indexOf("<form class=\"plan-add\"");
        int end = markup.indexOf("</form>", start);
        assertThat(start).isGreaterThan(0);
        assertThat(end).isGreaterThan(start);
        return markup.substring(start, end);
    }

    @Test
    @DisplayName("il modulo resta sotto gli esercizi gia' presenti")
    void theListStaysVisibleAboveTheForm() throws IOException {
        String markup = read(BUILDER);
        int list = markup.indexOf("id=\"plan-exercise-list\"");
        int form = markup.indexOf("data-plan-add-exercise");

        assertThat(list).isGreaterThanOrEqualTo(0);
        assertThat(form).isGreaterThan(list);
    }

    /**
     * Il bottone sta nel {@code <summary>}: da quando "aggiungi esercizio" e' una piega, e' lui il
     * comando che la apre, quindi viene per forza prima del modulo.
     *
     * <p>E sta <b>dentro</b> alla carta degli esercizi, in fondo alla lista: era una carta a se',
     * sotto, grande quanto quella degli esercizi per un comando solo.
     */
    @Test
    @DisplayName("il bottone apre la piega, in fondo alla lista e dentro la sua carta")
    void theRowOpensTheFoldInsideTheList() throws IOException {
        String markup = read(BUILDER);
        int list = markup.indexOf("id=\"plan-exercise-list\"");
        int fold = markup.indexOf("plan-add-fold", list);
        int title = markup.indexOf("id=\"plan-add-title\"", fold);
        int form = markup.indexOf("data-plan-add-exercise", fold);

        assertThat(list).isGreaterThan(0);
        assertThat(fold).isGreaterThan(list);
        assertThat(title).isGreaterThan(fold);
        assertThat(form).isGreaterThan(title);
        assertThat(markup)
                .as("non e' piu' una carta per conto suo")
                .doesNotContain("plan-add-card");
        assertThat(markup)
                .as("e' il bottone pieno della libreria, .plan-new, un livello piu' giu':"
                        + " li' aggiunge una scheda all'elenco, qui un esercizio alla scheda")
                .contains("class=\"plan-add-open plan-new\"")
                .contains("<span class=\"plan-new-plus\" aria-hidden=\"true\">+</span>");
    }

    /**
     * La prova che tiene insieme i due moduli. Le classi sono quelle della creazione guidata, non
     * copie con un altro nome: il disegno di una serie vive in un posto solo.
     */
    @Test
    @DisplayName("e' lo stesso modulo della creazione guidata, non una copia")
    void theFormIsTheCreationFlowsForm() throws IOException {
        String markup = read(BUILDER);

        assertThat(markup)
                .as("nome, note e serie con il vocabolario della creazione")
                .contains("class=\"plan-create-field plan-create-exercise-name\"")
                .contains("class=\"plan-create-field plan-create-exercise-notes\"")
                .contains("class=\"plan-create-set-row\"");
        assertThat(addForm(markup))
                .as("niente piu' procedura a passi in questa pagina")
                .doesNotContain("data-plan-add-multistep")
                .doesNotContain("data-plan-add-step")
                .doesNotContain("data-plan-add-next")
                .doesNotContain("data-plan-add-back");
    }

    /**
     * La riga viva e lo stampo che lo script clona sono lo stesso frammento: due copie sarebbero
     * due righe che il giorno in cui si aggiunge un quarto campo smettono di somigliarsi.
     */
    @Test
    @DisplayName("la riga e il suo stampo escono dallo stesso frammento")
    void theRowAndItsTemplateComeFromOneFragment() throws IOException {
        String markup = read(BUILDER);
        int shared = markup.split("plan-builder :: addSetFields", -1).length - 1;

        assertThat(shared).as("la riga viva e il <template>").isEqualTo(2);
        assertThat(markup).contains("th:fragment=\"addSetFields\"");
    }

    /**
     * I nomi sono piatti - {@code setReps} e non {@code exercises[0].sets[0].reps} - perche' la
     * stessa richiesta porta gia' tutta la scheda come {@code PlanSaveForm} (hx-include) e dei nomi
     * annidati finirebbero in quella stessa lista, sovrascrivendola.
     */
    @Test
    @DisplayName("le serie viaggiano col nome, con nomi piatti")
    void theSetsTravelWithTheNameUnderFlatNames() throws IOException {
        String markup = read(BUILDER);
        String controller = read(CONTROLLER);

        assertThat(setFields(markup))
                .contains("name=\"setReps\"")
                .contains("name=\"setWeightKg\"")
                .contains("name=\"setRestSeconds\"");
        assertThat(addForm(markup))
                .as("niente piu' contatore di serie da riempire dopo")
                .doesNotContain("name=\"sets\"");
        assertThat(controller)
                .contains("@RequestParam(name = \"setReps\", required = false) List<String> reps")
                .contains("setsIn(reps, weights, rests)");
    }

    @Test
    @DisplayName("il nome dell'esercizio non ha piu' il numero di fianco")
    void exerciseNameHasNoOrderBadge() throws IOException {
        String markup = read(BUILDER);
        String script = read(JS);
        String sheet = read(CSS);

        assertThat(markup).doesNotContain("plan-exercise-number");
        assertThat(script).doesNotContain("querySelector('.plan-exercise-number')");
        assertThat(sheet).doesNotContain(".plan-exercise-number");
    }

    @Test
    @DisplayName("una scheda vuota mostra uno stato vuoto utile")
    void emptyExerciseListExplainsTheNextAction() throws IOException {
        String markup = read(BUILDER);
        String sheet = read(CSS);

        assertThat(markup)
                .contains("class=\"plan-exercise-empty\"")
                .contains("plan.exercise.emptyTitle")
                .contains("plan.exercise.emptyBody")
                .contains("icon('gym')");
        assertThat(sheet)
                .contains(".plan-exercise-empty {")
                .contains("border: 1px dashed var(--line);");
    }

    @Test
    @DisplayName("il nome esercizio e' un campo libero, senza ricerca")
    void exerciseIsAPlainNameField() throws IOException {
        String markup = read(BUILDER);

        assertThat(markup)
                .contains("type=\"text\" name=\"exerciseName\"")
                .contains("placeholder=#{plan.add.exercisePlaceholder}")
                .doesNotContain("Cerca esercizio")
                .doesNotContain("Search exercise");
    }

    @Test
    @DisplayName("mandare il modulo salva subito la scheda")
    void submittingPersistsImmediately() throws IOException {
        String markup = read(BUILDER);
        String controller = read(CONTROLLER);
        String script = read(JS);

        assertThat(markup)
                .contains("data-plan-add-exercise")
                .contains("hx-target=\"#plan-builder\"")
                .contains("hx-swap=\"outerHTML\"")
                .contains("hx-include=\"#plan-save, [form='plan-save']\"")
                .doesNotContain("data-plan-draft-add-exercise");
        assertThat(controller)
                .contains("@RequestParam(\"exerciseName\") String name")
                .contains("model.addAttribute(\"savedKey\", \"saved.exercise\")");
        assertThat(script)
                .doesNotContain("form.matches('[data-plan-draft-add-exercise]')")
                .contains("form.matches('[data-plan-add-exercise]')")
                .contains("bar.hidden = true;");
    }

    /**
     * Lo script aggiunge una serie e ne toglie una, e nient'altro: il modulo nasce con una riga
     * gia' compilabile, quindi chi non ha lo script aggiunge comunque un esercizio.
     */
    @Test
    @DisplayName("lo script aggiunge e toglie una serie, e il modulo funziona senza")
    void javascriptOnlyAddsAndRemovesRows() throws IOException {
        String markup = read(BUILDER);
        String script = read(JS);

        assertThat(markup)
                .as("una riga gia' disegnata, non aperta dallo script")
                .contains("data-plan-add-set-row")
                .contains("data-plan-add-max-sets=");
        assertThat(script)
                .contains("data-plan-add-set-add")
                .contains("data-plan-add-set-remove")
                .contains("data-plan-add-set-template")
                .contains("htmx:afterSwap");
        assertThat(script)
                .as("niente piu' passi da far avanzare")
                .doesNotContain("data-plan-add-multistep");
    }
}
