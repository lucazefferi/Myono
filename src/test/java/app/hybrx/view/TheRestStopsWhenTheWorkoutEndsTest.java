package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Le righe di {@code app.js} toccate per i difetti del tracker (26/09), lette nel sorgente.
 *
 * <p><b>Una lettura del sorgente, e lo si sa.</b> Sono proprietà che si osservano solo eseguendo lo
 * script (la prima regola di {@code src/test/CLAUDE.md}), e qui non c'è un esecutore di JavaScript:
 * la prova vera è il dito nel browser, prima e dopo, a 360 e 390 - la spunta, «+30s», «Salta», la
 * spunta tolta, lo schermo congelato, «Termina» - scritta nel registro del lavoro. Questa tiene le
 * righe al loro posto, e ogni guardia prova anche la stesura sbagliata ({@code src/test/CLAUDE.md}:
 * una guardia fatta di un pattern prova anche il pattern). Riprodotti nel browser prima della
 * correzione:
 * <ul>
 *   <li><b>J1</b> - la pillola del recupero continuava sul riepilogo dopo «Termina» (D11 del 4a);</li>
 *   <li><b>J2</b> - una spunta fermata dalla validazione faceva partire il recupero lo stesso: lo
 *       {@code stopPropagation} della validazione non ferma gli ascolti dello stesso nodo;</li>
 *   <li><b>J3</b> - l'uscita da un campo con il modulo non valido non salvava e non diceva niente; e
 *       htmx manda {@code validation:failed} una volta per campo sbagliato, e
 *       {@code hybrxShowInvalid} svuota il modulo a ogni chiamata: con due campi ne restava una;</li>
 *   <li><b>E4</b> - la frase stava dentro alla scatola da 64 punti, alta 156, e spostava la spunta
 *       della riga di ottanta punti fra il tocco e il click.</li>
 * </ul>
 */
class TheRestStopsWhenTheWorkoutEndsTest {

    private static final Path JS = Path.of("src/main/resources/static/js/app.js");

    private static String js() throws IOException {
        return withoutComments(Files.readString(JS, StandardCharsets.UTF_8));
    }

    /** Toglie i commenti di riga e di blocco: parlano delle righe, e le nominano. */
    private static String withoutComments(String source) {
        return source.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)^\\s*//.*$", "");
    }

    /** Il blocco del recupero: dalla pillola al blocco dopo. */
    private static String restBlock(String js) {
        int start = js.indexOf("document.querySelector('[data-rest-timer]')");
        int end = js.indexOf("img[data-hide-on-error]", start);
        return start < 0 || end < 0 ? "" : js.substring(start, end);
    }

    private static final Pattern STOPS_WITHOUT_A_RUNNING_COUNTER = Pattern.compile(
            "document\\.body\\.addEventListener\\('htmx:afterSwap', function \\(\\) \\{\\s*"
            + "if \\(!document\\.querySelector\\('\\.session-counter\\[data-session-running\\]'\\)\\) \\{\\s*"
            + "spegni\\(\\);");

    /** J1: si spegne quando dopo uno scambio il contatore che corre non c'è più, e non all'invio di «Termina». */
    static boolean stopsWithTheWorkout(String js) {
        String block = restBlock(js);
        return STOPS_WITHOUT_A_RUNNING_COUNTER.matcher(block).find()
                && !block.contains("session-actions-finish");
    }

    /** J2: prima di far partire (o spegnere) il recupero, la domanda di casa sulla validazione. */
    static boolean asksTheValidationFirst(String js) {
        String block = restBlock(js);
        int listener = block.indexOf("document.addEventListener('submit'");
        if (listener < 0) {
            return false;
        }
        String submit = block.substring(listener);
        int asks = submit.indexOf("window.hybrxRefuses(premuto.form, premuto)");
        int acts = submit.indexOf("premuto.getAttribute('aria-pressed')");
        return asks >= 0 && acts > asks && submit.substring(asks, acts).contains("return;");
    }

    /** Il 422 del server su una spunta spegne il recupero partito all'invio. */
    static boolean aRefusedTickStopsTheRest(String js) {
        return Pattern.compile("addEventListener\\('htmx:responseError'[\\s\\S]{0,400}?status === 422"
                + "[\\s\\S]{0,200}?form\\.session-exercise-form'\\)\\) \\{\\s*spegni\\(\\);")
                .matcher(restBlock(js)).find();
    }

    /** J3: l'evento che htmx manda una volta, con l'elenco, e una frase per ognuno. */
    static boolean showsEveryHaltedField(String js) {
        int at = js.indexOf("'htmx:validation:halted'");
        if (at < 0 || js.contains("'htmx:validation:failed'")) {
            return false;
        }
        String listener = js.substring(at, js.indexOf("});", at));
        return listener.contains("window.hybrxShowEveryInvalid(field.form, errors.map(");
    }

    /** E4: le frasi di una griglia che lo chiede stanno sotto la griglia, prima di ogni altra ancora. */
    static boolean putsSentencesUnderTheGrid(String js) {
        return js.contains("var anchor = field.closest('[data-invalid-below]') || field.closest('.checkbox-row') || field;");
    }

    @Test
    @DisplayName("J1: la pillola si spegne quando il tracker non ha più il contatore che corre")
    void theRestStopsWithTheWorkout() throws IOException {
        assertThat(stopsWithTheWorkout(js())).isTrue();
    }

    @Test
    @DisplayName("J2: una spunta fermata dalla validazione non fa partire il recupero; un 422 lo spegne")
    void aRefusedTickStartsNothing() throws IOException {
        assertThat(asksTheValidationFirst(js())).isTrue();
        assertThat(aRefusedTickStopsTheRest(js())).isTrue();
    }

    @Test
    @DisplayName("J3 ed E4: all'uscita da un campo una frase per ogni campo sbagliato, sotto la griglia")
    void everyWrongFieldIsSaidUnderTheGrid() throws IOException {
        String js = js();
        assertThat(showsEveryHaltedField(js)).isTrue();
        assertThat(putsSentencesUnderTheGrid(js)).isTrue();
        assertThat(Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8))
                .as("e la scatola sbagliata si vede: [aria-invalid] da solo pesa meno di input.session-box")
                .contains("input.session-box[aria-invalid=\"true\"] { border-color: var(--danger); }");
        assertThat(js).as("la frase di una forma sbagliata e' quella del server, nella lingua della pagina")
                .contains("if (field.validity.patternMismatch && field.title) {");
        assertThat(js).as("e il rifiuto del server si vede: la frase del modulo, su un 422")
                .containsPattern("addEventListener\\('htmx:responseError'[\\s\\S]{0,300}closest\\('form\\[data-refused\\]'\\)"
                        + "[\\s\\S]{0,200}status !== 422");
    }

    @Test
    @DisplayName("le guardie vedono la stesura sbagliata")
    void theGuardsSeeTheWrongSpelling() throws IOException {
        String js = js();
        // J1 tolto, o legato all'invio di «Termina» invece che alla pagina che il server ha mandato.
        assertThat(stopsWithTheWorkout(js.replace("if (!document.querySelector('.session-counter[data-session-running]')) {",
                "if (false) {"))).isFalse();
        String block = restBlock(js);
        assertThat(stopsWithTheWorkout(js.replace(block, block + "\n  document.querySelector('form.session-actions-finish')")))
                .isFalse();
        // J2 tolto.
        assertThat(asksTheValidationFirst(js.replace("window.hybrxRefuses(premuto.form, premuto)", "false"))).isFalse();
        assertThat(aRefusedTickStopsTheRest(js.replace("detail.xhr.status === 422 && detail.elt", "false && detail.elt")))
                .isFalse();
        // J3 sull'evento sbagliato, o con la frase singola che svuota il modulo a ogni chiamata.
        assertThat(showsEveryHaltedField(js.replace("'htmx:validation:halted'", "'htmx:validation:failed'"))).isFalse();
        assertThat(showsEveryHaltedField(js.replace("window.hybrxShowEveryInvalid(field.form, errors.map(",
                "window.hybrxShowInvalid(field, errors.map("))).isFalse();
        // E4: la frase di nuovo dopo il campo.
        assertThat(putsSentencesUnderTheGrid(js.replace("field.closest('[data-invalid-below]') || ", ""))).isFalse();
    }
}
