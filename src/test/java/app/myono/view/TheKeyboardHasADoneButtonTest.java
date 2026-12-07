package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Sopra la tastiera dei numeri c'è «Fatto», che la chiude</b> (03/12, con la cattura della seduta e la tastiera numerica
 * dell'iPhone, in basso a destra un riquadro disegnato: <i>«Aggiungi un bottone qua per approvare/inserire che chiude la
 * tastiera»</i>). Nell'app la tastiera numerica non ha un tasto per chiudersi, e nemmeno la barra con la spunta di Safari.
 *
 * <p>Il bottone sta una volta sola nel guscio, nascosto; lo script lo scopre mentre il fuoco è in un campo di numeri (gli
 * stessi campi che si selezionano al tocco; dal 05/12 ogni campo che apre la tastiera, anche nei fogli, sopra al loro «Salva»),
 * solo con il dito, e toccato toglie
 * il fuoco al campo: la tastiera si chiude e il campo si salva come all'uscita. Fatti del sorgente: come si vede lo dicono le catture.
 */
class TheKeyboardHasADoneButtonTest {

    private static String read(String path) throws IOException {
        return Files.readString(Path.of(path), StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    @Test
    @DisplayName("il bottone nel guscio, fisso appena sopra la tastiera a destra, e lo script che lo accende e toglie il fuoco")
    void theDoneButtonIsWired() throws IOException {
        String layout = read("src/main/resources/templates/layout.html");
        assertThat(layout).contains("data-keyboard-done hidden").contains("#{keyboard.done}");
        String css = read("src/main/resources/static/css/app.css");
        String rule = css.substring(css.indexOf("\nbody button.keyboard-done,\nbody button.keyboard-done:active {"));
        rule = rule.substring(0, rule.indexOf("\n}"));
        // Appena sopra la tastiera, a destra, ovunque (05/12, Luca: «Sopra la tastiera OVUNQUE»; per qualche ora era
        // nell'angolo dello schermo): la cima della tastiera la dice la vista visibile, e lo script scrive --keyboard-done-top.
        assertThat(rule).contains("position: fixed;").contains("top: var(--keyboard-done-top, calc(100% - 52px));")
                .contains("right: calc(var(--safe-right) + 8px);").doesNotContain("--safe-top")
                // con top e bottom insieme un fisso si allunga fra i due: era alto 352 punti invece di 44 (05/12, banco)
                .contains("bottom: auto;");
        assertThat(css).doesNotContain(".checkin-save-row:has(> .keyboard-done)").doesNotContain("button.keyboard-done.is-in-sheet");
        String js = read("src/main/resources/static/js/app.js");
        String module = js.substring(js.indexOf(" * «Fatto» sopra la tastiera ("));
        module = module.substring(0, module.indexOf("})();"));
        assertThat(module).contains("matchMedia('(pointer: coarse)')")
                .contains("input[inputmode=\"decimal\"], input[inputmode=\"numeric\"], input[type=\"number\"], input.session-box")
                .contains("closest('[data-keyboard-done]')").contains("event.preventDefault();").contains(".blur();")
                .as("in un foglio aperto il tasto va nel foglio, nello strato in cima (05/12)").contains("placeFor(done, on ? field : null);")
                .contains("var home = sheet || document.body;").doesNotContain("!!field.closest('dialog[open]')")
                .as("sopra la tastiera: dalla cima della vista visibile")
                .contains("view.offsetTop + view.height - (done.offsetHeight || 44) - KEY_GAP")
                .contains("style.setProperty('--keyboard-done-top'");
    }

    /**
     * Dal 05/12 sopra ogni tastiera (Luca: <i>«ogni volta in cui si apre la tastiera per scrivere o per inserire dati qualsiasi
     * cosa [...] una pastiglia uguale allo stile della tastiera con scritto fatto, che toccata chiude la tastiera. Ovunque
     * nell'app, ovunque»</i>): i testi e le aree di testo come i numeri, la parola «Fatto» anche su Android. Dal 06/12 non è
     * più una pastiglia: ha la forma e il colore dei tasti della tastiera del telefono (Luca, con la cattura di Gboard: <i>«deve
     * rispettare la forma dei tasti della tastiera e il colore»</i>), il tasto grigio arrotondato di Gboard e quello dell'iPhone.
     */
    @Test
    @DisplayName("«Fatto» su ogni campo che apre la tastiera, con la parola e la forma e il colore dei tasti del telefono")
    void theDoneKeyIsOnEveryKeyboard() throws IOException {
        String js = read("src/main/resources/static/js/app.js");
        String module = js.substring(js.indexOf(" * «Fatto» sopra la tastiera ("));
        module = module.substring(0, module.indexOf("})();"));
        assertThat(module).contains("input[type=\"text\"]").contains("textarea").contains("[contenteditable=\"true\"]")
                .contains("el.matches(TYPED)").contains("event.target.closest(TYPED)");
        assertThat(read("src/main/resources/messages_it.properties")).contains("keyboard.done=Fatto\n");
        String css = read("src/main/resources/static/css/app.css");
        String android = css.substring(css.indexOf("body button.keyboard-done.is-android {"));
        android = android.substring(0, android.indexOf("}"));
        String ios = css.substring(css.indexOf("body button.keyboard-done.is-ios {"));
        ios = ios.substring(0, ios.indexOf("}"));
        assertThat(ios).contains("border-radius: 8px;").contains("background: #6a6a6a;");
        assertThat(android).contains("border-radius: 6px;").contains("background: #313737;").contains("color: #e3e3e3;");
        assertThat(css).doesNotContain("body button.keyboard-done.is-android {\n  border-radius: 999px;");
        assertThat(css).doesNotContain("body button.keyboard-done.is-android .keyboard-done-word { display: none; }");
    }

    /**
     * Il tasto ha lo stile della tastiera del telefono (03/12, con le catture: <i>«il bottone "fatto" è equivoco, bottone deve
     * avere stesso stile della tastiera (iPhone Android e web)»</i>): il grigio dell'iPhone, il tasto di Gboard su Android
     * (dal 05/12 con «Fatto»; dal 06/12 con la forma dei tasti, non a pastiglia), chiaro quando il telefono è chiaro. Non un bottone della casa: niente pieno nell'accento, niente vetro.
     */
    @Test
    @DisplayName("il tasto ha lo stile della tastiera di sistema, iPhone o Android, e non quello dei bottoni della casa")
    void theKeyLooksLikeTheKeyboard() throws IOException {
        String layout = read("src/main/resources/templates/layout.html");
        String button = layout.substring(layout.indexOf("<button type=\"button\" class=\"keyboard-done\""));
        button = button.substring(0, button.indexOf("</button>"));
        assertThat(button).doesNotContain("btn-primary").doesNotContain("class=\"btn ");
        String css = read("src/main/resources/static/css/app.css");
        assertThat(css).contains("body button.keyboard-done,\nbody button.keyboard-done:active {").contains("body button.keyboard-done.is-ios {")
                .contains("body button.keyboard-done.is-android {").contains("background: #6a6a6a;");
        String js = read("src/main/resources/static/js/app.js");
        assertThat(js).contains("done.classList.add(android ? 'is-android' : 'is-ios');");
    }

    /**
     * Toccata una casella della seduta, la riga si ferma sotto la testata ferma, con un margine (03/12, due catture: la riga 3
     * per metà sotto «In esecuzione», e com'era giusto, con l'aria sopra): l'iPhone la porta sopra la tastiera senza sapere
     * della testata. Una posizione, non uno scarto: ripetuta mentre la tastiera si apre arriva allo stesso punto.
     */
    @Test
    @DisplayName("la casella toccata si ferma sotto la testata ferma della seduta, a sedici punti")
    void theTouchedBoxClearsTheHead() throws IOException {
        String js = read("src/main/resources/static/js/app.js");
        String module = js.substring(js.indexOf(" * «Fatto» sopra la tastiera ("));
        module = module.substring(0, module.indexOf("})();"));
        assertThat(module).contains("document.querySelector('.session-top.is-running')")
                .contains("field.closest('.session-cell')").contains("HEAD_MARGIN = 16")
                .contains("window.scrollTo({ top: window.scrollY - under, left: 0, behavior: 'instant' });");
    }

    /**
     * «Fatto» rimette la vista dov'era al tocco della casella (03/12: <i>«Quando premo fatto per approvare il valore che ho
     * inserito, la vista deve tornare esattamente a come era quando ho cliccato il box»</i>): la posizione si prende al tocco
     * della prima casella, prima che la tastiera o la testata la spostino, e si rimette mentre la tastiera si chiude. Uscendo in
     * un altro modo non si rimette niente.
     */
    @Test
    @DisplayName("«Fatto» rimette la vista dov'era al tocco della casella, anche mentre la tastiera si chiude")
    void doneGoesBackWhereItWas() throws IOException {
        String js = read("src/main/resources/static/js/app.js");
        String module = js.substring(js.indexOf(" * «Fatto» sopra la tastiera ("));
        module = module.substring(0, module.indexOf("})();"));
        assertThat(module).contains("if (touched && !typing()) restoreTo = window.scrollY;")
                .contains("backTo = restoreTo;").contains("window.scrollTo({ top: backTo, left: 0, behavior: 'instant' });")
                .as("uscendo in un altro modo si dimentica").contains("if (!on) restoreTo = null;");
    }

    /**
     * <b>Un foglio chiuso non si porta via il tasto</b> (07/12, Luca, con la cattura della seduta e la tastiera dei numeri aperta
     * senza il tasto: <i>«Manca bottone fatto, deve essere ovunque»</i>). Scrivendo in un foglio il tasto va dentro al foglio; un
     * foglio chiuso si toglie dal documento (#trend-slot si svuota: «Sostituisci per oggi», il trend), e il tasto se ne andava
     * con lui. Lo script lo cercava nella pagina a ogni passo, non lo trovava, e fino a ricaricare non c'era più su nessun campo.
     * Ora lo tiene per riferimento e lo riporta nel guscio appena non si scrive, o al campo dopo se il foglio è sparito prima.
     * Sul banco col dito (Chromium, la vista accorciata come la WebView dell'iPhone): prima «non c'è», dopo «visibile nel guscio».
     */
    @Test
    @DisplayName("un foglio chiuso e tolto dal documento non si porta via «Fatto»: il tasto si tiene e torna nel guscio")
    void theKeyOutlivesAClosedSheet() throws IOException {
        String js = read("src/main/resources/static/js/app.js");
        String module = js.substring(js.indexOf(" * «Fatto» sopra la tastiera ("));
        module = module.substring(0, module.indexOf("})();"));
        String update = module.substring(module.indexOf("function update() {"));
        update = update.substring(0, update.indexOf("\n  }\n"));
        assertThat(update).as("il tasto non si cerca nella pagina a ogni passo: dopo un foglio tolto non c'è più")
                .doesNotContain("querySelector('[data-keyboard-done]')")
                .as("senza un campo torna nel guscio").contains("placeFor(done, on ? field : null);");
        assertThat(module).as("uno solo, preso all'avvio").containsOnlyOnce("document.querySelector('[data-keyboard-done]')");
    }

    /** Solo con la tastiera a schermo (03/12: «se non c'è tastiera a schermo non c'è nemmeno il bottone»). */
    @Test
    @DisplayName("il tasto c'è solo con la tastiera a schermo: la vista visibile più bassa di quella piena")
    void onlyWithTheKeyboardOnScreen() throws IOException {
        String js = read("src/main/resources/static/js/app.js");
        String module = js.substring(js.indexOf(" * «Fatto» sopra la tastiera ("));
        module = module.substring(0, module.indexOf("})();"));
        assertThat(module).contains("return window.visualViewport.height < fullHeight - KEYBOARD_MIN;")
                .contains("done.hidden = !on || !keyboardShown();")
                .contains("window.visualViewport.addEventListener('resize', update);");
    }
}
