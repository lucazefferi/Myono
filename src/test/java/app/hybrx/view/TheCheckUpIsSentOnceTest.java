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
 * Il check-up parte una volta sola, anche con tre tocchi sul salva (taglio 7, D9 a, 26/09).
 *
 * <p><b>Prima.</b> Tre tocchi sul salva a 150 ms (il POST fermato dal browser prima del server): tre POST.
 * {@code checkin.js} metteva {@code is-saving} e non fermava un secondo invio; ogni salvataggio con le
 * considerazioni pagava una lettura, e consumava uno dei dodici salvataggi dell'ora.
 *
 * <p><b>Ora.</b> Dopo il primo invio valido il modulo si segna e ogni invio dopo si ferma, senza spegnere
 * il bottone prima che il modulo parta (la regola del salva). Il segno si toglie quando la pagina torna
 * dalla cache con «Indietro» ({@code pageshow} con {@code persisted}: critica della pagina, E9), o il salva
 * resterebbe fermo per sempre. Il server regge da solo il resto: le stesse parole non si rileggono
 * ({@code TheSameWordsAreReadOnceIT}).
 *
 * <p><b>È una guardia sul sorgente, detta tale</b>: la garanzia è la prova col dito (tre tocchi, un POST;
 * «Indietro» e di nuovo il salva), registrata nel rapporto del taglio.
 */
class TheCheckUpIsSentOnceTest {

    private static final Path SCRIPT = Path.of("src/main/resources/static/js/checkin.js");

    private static final String THE_OLD_HANDLER = """
            form.addEventListener('submit', function (event) {
              syncCompletion();
              if (!submit || submit.disabled) { event.preventDefault(); return; }
              submit.classList.add('is-saving');
            });
            """;

    @Test
    @DisplayName("il secondo invio si ferma, e «Indietro» toglie il segno")
    void theSecondSubmitStops() throws IOException {
        String script = Files.readString(SCRIPT, StandardCharsets.UTF_8);
        assertThat(stopsTheSecondSubmit(script)).isTrue();
        assertThat(script).contains("pageshow").contains("persisted");
    }

    /**
     * L'ordine e le condizioni, sul codice senza commenti (verifica delle prove, 27/09). Il segno si mette
     * <b>dopo</b> il controllo del foglio: messo prima, un tocco a foglio incompleto (fermato, niente parte)
     * lasciava il segno, e il salva restava bloccato per sempre anche a foglio completo (V22). E il
     * {@code pageshow} lo toglie davvero, e prima di ogni uscita: la prova chiedeva solo le parole
     * {@code pageshow} e {@code persisted} nel file, e un gestore che non toglieva il segno passava (V12).
     */
    @Test
    @DisplayName("il segno dopo il controllo del foglio, e «Indietro» lo toglie prima di tutto")
    void theMarkComesAfterTheCheckAndGoesOnBack() throws IOException {
        String code = ScriptSource.code(SCRIPT);
        String submit = ScriptSource.handler(code, "submit", "dataset.sent");
        int stop = ScriptSource.at(submit, "if\\s*\\(form\\.dataset\\.sent === '1'\\)\\s*\\{\\s*event\\.preventDefault\\(\\);\\s*return;");
        int sync = submit.indexOf("syncCompletion();");
        int check = ScriptSource.at(submit, "if\\s*\\(!submit \\|\\| submit\\.disabled\\)\\s*\\{\\s*event\\.preventDefault\\(\\);\\s*return;");
        int mark = submit.indexOf("form.dataset.sent = '1';");
        assertThat(stop).as("prima si ferma il secondo invio").isPositive();
        assertThat(sync).as("poi il foglio si ricontrolla").isGreaterThan(stop);
        assertThat(check).as("e un foglio incompleto si ferma senza segno").isGreaterThan(sync);
        assertThat(mark).as("il segno solo dopo, per un invio che parte").isGreaterThan(check);

        String back = ScriptSource.handler(code, "pageshow", "persisted");
        int persisted = ScriptSource.at(back, "if\\s*\\(!event\\.persisted\\)\\s*return;");
        int unmark = back.indexOf("delete form.dataset.sent;");
        assertThat(persisted).as("solo per una pagina tornata dalla cache").isPositive();
        assertThat(unmark).as("il segno si toglie").isGreaterThan(persisted);
        int afterPersisted = back.indexOf("return;", persisted) + "return;".length();
        assertThat(back.substring(afterPersisted, unmark)).as("prima di ogni altra uscita").doesNotContain("return");
    }

    /**
     * «Tue considerazioni» chiusa di default anche con lo script (la richiesta scritta: <i>«chiuso di default ed
     * espandibile»</i>, T7-D19). Le prove guardavano il frammento, e uno script che la apriva al caricamento
     * restava verde (verifica delle prove, V17, 27/09): lo script del check-up apre solo il foglio.
     */
    @Test
    @DisplayName("lo script del check-up apre solo il foglio, mai una piega")
    void theScriptOpensOnlyTheSheet() throws IOException {
        assertThat(opensSomethingElse(ScriptSource.code(SCRIPT))).isEmpty();
        assertThat(opensSomethingElse("card.querySelectorAll('details.your-take').forEach(function (d) { d.open = true; });"))
                .as("la guardia vede una piega aperta").isNotEmpty();
        assertThat(opensSomethingElse("take.setAttribute('open', '');")).as("in ogni grafia").isNotEmpty();
        assertThat(opensSomethingElse("else dialog.setAttribute('open', '');")).as("e lascia il foglio").isEmpty();
    }

    /** Chi viene aperto, se non è il foglio: {@code x.open = true} o {@code x.setAttribute('open', ...)}. */
    static java.util.List<String> opensSomethingElse(String code) {
        java.util.List<String> opened = new java.util.ArrayList<>();
        java.util.regex.Matcher open = Pattern.compile("(\\w+)\\s*\\.\\s*(?:open\\s*=\\s*true|setAttribute\\(\\s*['\"]open['\"]|toggleAttribute\\(\\s*['\"]open['\"])")
                .matcher(code);
        while (open.find()) {
            if (!"dialog".equals(open.group(1))) {
                opened.add(open.group());
            }
        }
        return opened;
    }

    @Test
    @DisplayName("la guardia vede il gestore di prima")
    void theGuardSeesTheOldHandler() {
        assertThat(stopsTheSecondSubmit(THE_OLD_HANDLER)).isFalse();
    }

    /** Il gestore dell'invio guarda un segno messo al primo invio e ferma quelli dopo. */
    static boolean stopsTheSecondSubmit(String script) {
        String code = script.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)^\\s*//.*$", "");
        int at = code.indexOf("addEventListener('submit'");
        if (at < 0) {
            return false;
        }
        String handler = code.substring(at, Math.min(code.length(), at + 1200));
        return Pattern.compile("dataset\\.sent\\s*===?\\s*'1'[^;]*\\)\\s*\\{[^}]*preventDefault").matcher(handler).find()
                && Pattern.compile("dataset\\.sent\\s*=\\s*'1'").matcher(handler).find();
    }
}
