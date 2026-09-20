package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PlanAddMultiStepTest {

    private static final Path BUILDER =
            Path.of("src/main/resources/templates/fragments/plan-builder.html");
    private static final Path JS = Path.of("src/main/resources/static/js/app.js");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path CONTROLLER =
            Path.of("src/main/java/app/hybrx/controller/TrainingPlanController.java");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("il form multi-step resta sotto gli esercizi gia' presenti")
    void theListStaysVisibleAboveTheWizard() throws IOException {
        String markup = read(BUILDER);
        int list = markup.indexOf("id=\"plan-exercise-list\"");
        int wizard = markup.indexOf("data-plan-add-multistep");

        assertThat(list).isGreaterThanOrEqualTo(0);
        assertThat(wizard).isGreaterThan(list);
        assertThat(markup)
                .contains("data-plan-add-step=\"1\"")
                .contains("data-plan-add-step=\"2\"")
                .contains("data-plan-add-step=\"3\"");
    }

    /**
     * <p>L'ancora e' la CARTA e non il modulo: da quando "aggiungi esercizio" e' una piega, il
     * titolo sta nel {@code <summary>} - cioe' prima del modulo, non dentro. La regola che questa
     * prova tiene ferma non e' cambiata (prima il titolo, poi i tre passi), e cercare dal modulo
     * la faceva fallire su un ordine giusto.
     */
    @Test
    @DisplayName("il titolo viene prima della progress bar")
    void titleComesBeforeProgress() throws IOException {
        String markup = read(BUILDER);
        int card = markup.indexOf("plan-add-card");
        int title = markup.indexOf("id=\"plan-add-title\"", card);
        int progress = markup.indexOf("class=\"plan-add-progress\"", card);

        assertThat(card).isGreaterThan(0);
        assertThat(title).isGreaterThan(card);
        assertThat(progress).isGreaterThan(title);
    }

    @Test
    @DisplayName("la progressione usa la barra sottile sopra i tre step")
    void progressUsesTheThirdTrackStyle() throws IOException {
        String markup = read(BUILDER);
        String sheet = read(CSS);

        assertThat(markup).contains("data-plan-add-multistep data-step=\"1\"");
        assertThat(sheet)
                .contains(".plan-add-progress::before,")
                .contains(".plan-add-progress::after")
                .contains("--plan-add-progress: 33.333%;")
                .contains("data-step=\"2\"")
                .contains("--plan-add-progress: 66.666%;")
                .contains("data-step=\"3\"")
                .contains("--plan-add-progress: 100%;")
                .doesNotContain(".plan-add-progress li + li::before");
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
    @DisplayName("il nome esercizio ha un placeholder e un esempio, non una ricerca")
    void exerciseFieldHasHelpfulCopyWithoutSearch() throws IOException {
        String markup = read(BUILDER);

        assertThat(markup)
                .contains("placeholder=#{plan.add.exercisePlaceholder}")
                .contains("class=\"plan-add-field-hint\"")
                .contains("plan.add.exerciseHint")
                .doesNotContain("Cerca esercizio")
                .doesNotContain("Search exercise");
    }

    @Test
    @DisplayName("le serie sono un input numerico, non una ruota")
    void setsAreANumberInput() throws IOException {
        String markup = read(BUILDER);

        assertThat(markup)
                .contains("class=\"plan-add-sets-input\" type=\"number\" name=\"sets\"")
                .contains("min=\"0\" max=\"12\" step=\"1\" value=\"3\"")
                .doesNotContain("plan-add-set-wheel")
                .doesNotContain("<select class=\"plan-add-set-wheel\"");
    }

    @Test
    @DisplayName("il passo esercizio e' un nome libero, senza ricerca")
    void exerciseIsAPlainNameField() throws IOException {
        String markup = read(BUILDER);

        assertThat(markup)
                .contains("type=\"text\" name=\"exerciseName\"")
                .doesNotContain("Cerca esercizio")
                .doesNotContain("Search exercise");
    }

    @Test
    @DisplayName("l'ultimo passo salva subito la scheda")
    void finalStepPersistsImmediately() throws IOException {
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

    @Test
    @DisplayName("lo script guida avanti e indietro")
    void javascriptEnhancesThePlainForm() throws IOException {
        String script = read(JS);

        assertThat(script)
                .contains("data-plan-add-next")
                .contains("data-plan-add-back")
                .contains("reportValidity")
                .contains("htmx:afterSwap");
    }

    @Test
    @DisplayName("l'input serie usa tutta la larghezza del passo")
    void numberInputHasItsCompactStyle() throws IOException {
        String sheet = read(CSS);

        assertThat(sheet)
                .contains(".plan-add-multistep .plan-add-sets-input")
                .contains("width: 100%;")
                .contains("min-height: 54px;");
    }
}
