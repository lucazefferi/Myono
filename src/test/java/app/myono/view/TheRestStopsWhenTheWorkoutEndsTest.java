package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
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
 *       {@code myonoShowInvalid} svuota il modulo a ogni chiamata: con due campi ne restava una;</li>
 *   <li><b>E4</b> - la frase stava dentro alla scatola da 64 punti, alta 156, e spostava la spunta
 *       della riga di ottanta punti fra il tocco e il click.</li>
 * </ul>
 *
 * <p><b>Le guardie leggono la condizione e l'assegnazione, non il nome</b> (verifica delle prove,
 * 26/09, V9-V14: sedici mutazioni su ventisei erano verdi, e sei di loro qui). Un secondo ascolto che
 * spegne la pillola al tocco di «Termina», scritto con un altro selettore; una domanda sulla
 * validazione che non e' mai vera; la frase del 422 vuota, o che non se ne va; le frasi di tutti i
 * campi sul campo lasciato, o che si accumulano: tutte passavano. Adesso ogni spegnimento del
 * recupero deve stare in un ascolto con una delle sue ragioni scritte, e le altre righe si leggono
 * intere. E le due righe nuove del 26/09: la frase del tracker intero portata in vista dopo uno
 * scambio (verifica browser D3) e il numero del piano che non si accende sopra un valore rifiutato
 * (D6).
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

    /**
     * Le sole ragioni per spegnere il recupero: la pagina senza il contatore che corre (J1), un 422
     * sulla spunta, la spunta tolta o a metà (29/12), «Salta». Un ascolto che spegne per altro - il tocco di «Termina»,
     * con qualunque selettore - no (V9).
     */
    private static final java.util.List<String> REASONS_TO_STOP = java.util.List.of(
            "'.session-counter[data-session-running]'", "detail.xhr.status === 422",
            "event.detail.outcome !== 'done'", "closest('[data-rest-stop]')");

    /** J1: si spegne quando dopo uno scambio il contatore che corre non c'è più, e non all'invio di «Termina». */
    static boolean stopsWithTheWorkout(String js) {
        String block = restBlock(js);
        if (!STOPS_WITHOUT_A_RUNNING_COUNTER.matcher(block).find()) {
            return false;
        }
        String[] listeners = block.split("addEventListener\\(");
        for (int i = 1; i < listeners.length; i++) {
            String listener = listeners[i];
            if (listener.contains("spegni();") && REASONS_TO_STOP.stream().noneMatch(listener::contains)) {
                return false;
            }
        }
        return true;
    }

    /**
     * J2: prima di accendere la spunta e di dire al recupero cosa ha fatto ({@code set-ticked}, 29/12; fino ad allora
     * il recupero ascoltava l'invio da se'), la domanda di casa sulla validazione - la condizione intera, e il ritorno
     * subito dopo: un {@code if} che non e' mai vero passava (V10). E il recupero ascolta solo quella notizia.
     */
    static boolean asksTheValidationFirst(String js) {
        int tick = js.indexOf("tick.matches('button[name=\"toggle\"]')");
        if (tick < 0 || restBlock(js).contains("addEventListener('submit'")) {
            return false;
        }
        String submit = js.substring(tick, js.indexOf("}, true);", tick));
        Matcher asks = Pattern.compile("if \\(window\\.myonoRefuses && "
                + "window\\.myonoRefuses\\(tick\\.form, tick\\)\\) return;").matcher(submit);
        return asks.find() && submit.indexOf("answer(tick)") > asks.start()
                && restBlock(js).contains("addEventListener('set-ticked'");
    }

    /** Il 422 del server su una spunta spegne il recupero partito all'invio. */
    static boolean aRefusedTickStopsTheRest(String js) {
        return Pattern.compile("addEventListener\\('htmx:responseError'[\\s\\S]{0,400}?status === 422"
                + "[\\s\\S]{0,200}?form\\.session-exercise-form'\\)\\) \\{\\s*spegni\\(\\);")
                .matcher(restBlock(js)).find();
    }

    /**
     * J3: l'evento che htmx manda una volta, con l'elenco, solo per un campo del tracker, e una frase
     * per ognuno dei campi dell'elenco - non tutte sul campo lasciato (V11). E la funzione che le dice
     * svuota prima il modulo, una volta: senza, si accumulano a ogni uscita (V14).
     */
    static boolean showsEveryHaltedField(String js) {
        int at = js.indexOf("'htmx:validation:halted'");
        if (at < 0 || js.contains("'htmx:validation:failed'")) {
            return false;
        }
        String listener = js.substring(at, js.indexOf("});", at) + 3);
        return listener.contains("field.matches('form[data-autosave] [data-autosave-field]')")
                && listener.contains("window.myonoShowEveryInvalid(field.form, "
                        + "errors.map(function (error) { return error.elt; }));")
                && Pattern.compile("window\\.myonoShowEveryInvalid = function \\(form, fields\\) \\{\\s*"
                        + "clear\\(form\\);\\s*fields\\.forEach\\(function \\(field\\) \\{\\s*"
                        + "show\\(field, messageFor\\(field\\)\\);").matcher(js).find();
    }

    /**
     * Il 422 del server si vede: la frase e' quella che il server ha scritto sul modulo (V12), e se ne
     * va al primo salvataggio riuscito (V13).
     */
    static boolean theRefusalIsSaidAndGoes(String js) {
        return js.contains("frase.textContent = modulo.dataset.refused;")
                && Pattern.compile("if \\(rifiuto && event\\.detail\\.successful\\) \\{\\s*rifiuto\\.remove\\(\\);")
                        .matcher(js).find();
    }

    /**
     * D3: dopo uno scambio che ha messo un tracker NUOVO, la sua frase in cima si porta in vista; lo
     * scambio di una carta lascia il tracker di prima, e la sua frase vecchia no.
     */
    static boolean bringsTheTrackerSentenceIntoView(String js) {
        return Pattern.compile("addEventListener\\('htmx:afterSettle', function \\(\\) \\{\\s*"
                + "var tracker = document\\.getElementById\\('workout-tracker'\\);\\s*"
                + "if \\(!tracker \\|\\| tracker === trackerVisto\\) \\{\\s*return;\\s*\\}\\s*"
                + "trackerVisto = tracker;\\s*"
                + "var frase = tracker\\.querySelector\\(':scope > \\[data-arrive-here\\]'\\);\\s*"
                + "if \\(frase && frase\\.getClientRects\\(\\)\\.length\\) \\{\\s*"
                + "frase\\.scrollIntoView\\(\\{ block: 'center'").matcher(js).find();
    }

    /** D6: il numero del piano si accende solo sopra un valore che il campo prende. */
    static boolean lightsOnlyAValidChange(String js) {
        return js.contains("cella.classList.toggle('is-changed', campo.checkValidity() && "
                + "!uguali(campo.value, piano.textContent));");
    }

    /** E4: le frasi di una griglia che lo chiede stanno sotto la griglia, prima di ogni altra ancora. */
    static boolean putsSentencesUnderTheGrid(String js) {
        return js.contains("var anchor = field.closest('[data-invalid-below]') || ");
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
    @DisplayName("il 422 dice la frase del server e se ne va; la frase del tracker nuovo in vista; il piano acceso solo sul valido")
    void theRefusalTheClosedSentenceAndThePlan() throws IOException {
        String js = js();
        assertThat(theRefusalIsSaidAndGoes(js)).isTrue();
        assertThat(bringsTheTrackerSentenceIntoView(js)).isTrue();
        assertThat(lightsOnlyAValidChange(js)).isTrue();
    }

    @Test
    @DisplayName("le guardie vedono la stesura sbagliata")
    void theGuardsSeeTheWrongSpelling() throws IOException {
        String js = js();
        // J1 tolto, o legato all'invio di «Termina» invece che alla pagina che il server ha mandato.
        assertThat(stopsWithTheWorkout(js.replace("if (!document.querySelector('.session-counter[data-session-running]')) {",
                "if (false) {"))).isFalse();
        String block = restBlock(js);
        assertThat(stopsWithTheWorkout(js.replace(block, block + "\n  document.addEventListener('click', function (event) {"
                + " if (event.target.closest('form.session-actions-finish')) { spegni(); } });"))).isFalse();
        // J2 tolto.
        assertThat(asksTheValidationFirst(js.replace("window.myonoRefuses(tick.form, tick)", "false"))).isFalse();
        assertThat(aRefusedTickStopsTheRest(js.replace("detail.xhr.status === 422 && detail.elt", "false && detail.elt")))
                .isFalse();
        // J3 sull'evento sbagliato, o con la frase singola che svuota il modulo a ogni chiamata.
        assertThat(showsEveryHaltedField(js.replace("'htmx:validation:halted'", "'htmx:validation:failed'"))).isFalse();
        assertThat(showsEveryHaltedField(js.replace("window.myonoShowEveryInvalid(field.form, errors.map(",
                "window.myonoShowInvalid(field, errors.map("))).isFalse();
        // E4: la frase di nuovo dopo il campo.
        assertThat(putsSentencesUnderTheGrid(js.replace("field.closest('[data-invalid-below]') || ", ""))).isFalse();
        // Le sei della verifica delle prove, V9-V14, che qui erano verdi.
        assertThat(stopsWithTheWorkout(js.replace(block, block
                + "\n  document.addEventListener('submit', function (event) { if (event.target.matches('form[action$=\"/finish\"]')) { spegni(); } });")))
                .as("V9").isFalse();
        assertThat(asksTheValidationFirst(js.replace("window.myonoRefuses && window.myonoRefuses(tick.form",
                "!window.myonoRefuses && window.myonoRefuses(tick.form"))).as("V10").isFalse();
        assertThat(showsEveryHaltedField(js.replace("errors.map(function (error) { return error.elt; })",
                "errors.map(function (error) { return field; })"))).as("V11").isFalse();
        assertThat(theRefusalIsSaidAndGoes(js.replace("frase.textContent = modulo.dataset.refused;",
                "frase.textContent = '';"))).as("V12").isFalse();
        assertThat(theRefusalIsSaidAndGoes(js.replace("rifiuto.remove();", "rifiuto.hidden = false;")))
                .as("V13").isFalse();
        assertThat(showsEveryHaltedField(js.replace("window.myonoShowEveryInvalid = function (form, fields) {\n    clear(form);",
                "window.myonoShowEveryInvalid = function (form, fields) {"))).as("V14").isFalse();
        // E le due righe nuove.
        assertThat(bringsTheTrackerSentenceIntoView(js.replace("if (!tracker || tracker === trackerVisto) {",
                "if (!tracker) {"))).isFalse();
        assertThat(lightsOnlyAValidChange(js.replace("campo.checkValidity() && !uguali(", "!uguali("))).isFalse();
    }
}
