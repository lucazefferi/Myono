package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Quello che si scrive mentre il coach risponde resta nella casella (taglio 7, D3, 26/09).
 *
 * <p><b>Prima.</b> Col dito, sul banco con il fornitore finto a 3 secondi: scritto «E quante di palestra?»
 * mentre la prima risposta viaggiava, all'arrivo la casella era vuota, a 390 e a 360. La casella la svuotava
 * già {@code htmx:beforeRequest} alla partenza; un secondo ascolto, su {@code htmx:afterRequest}, la svuotava
 * di nuovo all'arrivo, e toglieva solo quello che si era scritto dopo. Il modello ci mette 10-15 secondi: è
 * il momento in cui si scrive la domanda dopo.
 *
 * <p><b>Ora.</b> Nessun ascolto dopo la risposta scrive nella casella della chat, salvo per rimettere la
 * domanda rifiutata: e quello la rimette <b>solo in una casella vuota e senza una dettatura in corso</b>
 * (critica della pagina, E4: il prossimo risultato del microfono riscrive «partenza + detto» e cancellerebbe
 * il testo appena rimesso); altrimenti la domanda resta sullo schermo in una bolla «Non inviato».
 *
 * <p><b>È una guardia sul sorgente, detta tale</b> (critica del server, rischi minori): il comportamento si
 * vede a runtime, e la garanzia è la prova col dito, registrata nel rapporto del taglio. Qui si tiene
 * soltanto la forma, con la prova della guardia.
 */
class WhatYouTypeWhileItAnswersStaysTest {

    private static final Path SCRIPT = Path.of("src/main/resources/static/js/app.js");

    /** Il blocco tolto il 26/09, com'era: la guardia lo deve riconoscere. */
    private static final String THE_OLD_BLOCK = """
            document.body.addEventListener('htmx:afterRequest', function (event) {
              var modulo = event.detail && event.detail.elt;
              if (!modulo || !modulo.classList || !modulo.classList.contains('chat-form')) {
                return;
              }
              var casella = modulo.querySelector('#chat-input');
              if (casella) {
                casella.value = '';
              }
            });
            """;

    @Test
    @DisplayName("nessun ascolto di fine richiesta svuota la casella della chat")
    void nothingEmptiesTheBoxWhenTheAnswerArrives() throws IOException {
        assertThat(emptiersAfterTheAnswer(Files.readString(SCRIPT, StandardCharsets.UTF_8))).isEmpty();
    }

    @Test
    @DisplayName("la guardia vede il blocco di prima")
    void theGuardSeesTheOldBlock() {
        assertThat(emptiersAfterTheAnswer(THE_OLD_BLOCK)).hasSize(1);
    }

    /**
     * Le condizioni, sul codice senza commenti (verifica delle prove, V19, 27/09): prima la prova chiedeva le
     * parole {@code .value.trim()}, {@code listening} e {@code bubble-not-sent} nel corpo, e con la classe della
     * dettatura sbagliata ({@code #mic-button.is-listening}, che il microfono non mette mai) la domanda si
     * riscriveva sotto una dettatura in corso, verde. Ora la classe è quella che il microfono mette davvero - il
     * legame sui due lati - e la domanda torna nella casella solo se è vuota e il microfono non ascolta.
     */
    @Test
    @DisplayName("la domanda rifiutata torna solo in una casella vuota, e mai durante una dettatura")
    void theRefusedQuestionComesBackOnlyToAnEmptyBox() throws IOException {
        String code = ScriptSource.code(ScriptSource.APP);
        String body = ScriptSource.function(code, "rimettiLaDomanda");
        assertThat(body).as("la funzione che rimette la domanda").isNotEmpty();

        Matcher listening = Pattern.compile("var listening = document\\.querySelector\\(\"#mic-button\\.([\\w-]+)\"\\);")
                .matcher(body);
        assertThat(listening.find()).as("la dettatura in corso si legge dal microfono").isTrue();
        String micBlock = code.substring(code.indexOf("document.getElementById('mic-button')"));
        assertThat(micBlock).as("ed è la classe che il microfono mette quando ascolta")
                .contains("button.classList.add('" + listening.group(1) + "')");

        assertThat(ScriptSource.at(body, "if\\s*\\(box && !box\\.value\\.trim\\(\\) && !listening\\)\\s*\\{\\s*box\\.value = back\\.text;"))
                .as("nella casella solo se è vuota e nessuno detta").isPositive();
        assertThat(body).as("altrimenti in una bolla «Non inviato»").contains("bubble-not-sent");
    }

    /** Gli ascolti di {@code htmx:afterRequest}/{@code afterSwap} che parlano della chat e scrivono {@code value = ''}. */
    static List<String> emptiersAfterTheAnswer(String script) {
        String code = script.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)^\\s*//.*$", "");
        List<String> found = new ArrayList<>();
        Matcher listener = Pattern.compile("addEventListener\\(\\s*['\"]htmx:(afterRequest|afterSwap|afterSettle)['\"]")
                .matcher(code);
        while (listener.find()) {
            String body = block(code, code.indexOf('{', listener.end()));
            boolean aboutTheChat = body.contains("chat-form") || body.contains("chat-input");
            if (aboutTheChat && Pattern.compile("\\.value\\s*=\\s*(''|\"\")").matcher(body).find()) {
                found.add(body);
            }
        }
        return found;
    }

    static String functionBody(String script, String name) {
        int at = script.indexOf("function " + name + "(");
        return at < 0 ? "" : block(script, script.indexOf('{', at));
    }

    private static String block(String code, int open) {
        if (open < 0) {
            return "";
        }
        int depth = 0;
        for (int i = open; i < code.length(); i++) {
            if (code.charAt(i) == '{') {
                depth++;
            } else if (code.charAt(i) == '}' && --depth == 0) {
                return code.substring(open, i + 1);
            }
        }
        return code.substring(open);
    }
}
