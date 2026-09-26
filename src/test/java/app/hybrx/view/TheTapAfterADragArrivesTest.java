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
 * <b>Il tocco dopo un trascinamento arriva al primo colpo.</b>
 *
 * <p>Il cerchio di una seduta è un {@code <label>}: dopo un trascinamento il click che il browser fa
 * seguire al rilascio sceglierebbe il radio e aprirebbe il pannello, e {@code swallowNextClick} lo
 * mangia. Lo mangiava con un ascolto {@code once} sul documento, e <b>col dito nessun click segue un
 * trascinamento</b>: l'ascolto restava lì fino al primo tocco vero, e se lo prendeva. Misurato nel
 * browser col dito (verifica del 26/09, 8 casi su 8): «Salva modifiche», «Annulla», il cerchio di
 * un'altra seduta, la freccia della settimana - il primo tocco non arrivava, il secondo sì, anche
 * dopo un secondo di attesa e anche dopo un trascinamento che non aveva spostato niente.
 *
 * <p>Ora si disarma al {@code pointerdown} successivo - un tocco nuovo non è il click del
 * trascinamento - e comunque dopo un tempo breve. Il comportamento vero si misura col dito vero
 * (CDP, skill controllo-ui); il progetto non ha un banco che esegua lo script, quindi qui si legge
 * che la funzione si disarmi, con la prova della guardia sulla stesura di prima.
 */
class TheTapAfterADragArrivesTest {

    private static final Path JS = Path.of("src/main/resources/static/js/app.js");

    @Test
    @DisplayName("l'ascolto che mangia il click si toglie al tocco successivo, e da solo dopo poco")
    void theSwallowDisarms() throws IOException {
        String js = withoutComments(Files.readString(JS, StandardCharsets.UTF_8));
        String swallow = function(js, "swallowNextClick");

        assertThat(disarms(swallow)).as(swallow).isTrue();
        assertThat(js)
                .as("e si arma ancora dopo ogni trascinamento: col mouse il click segue davvero, e"
                        + " aprirebbe il pannello della seduta appena lasciata")
                .containsPattern("reset\\(\\);\\s+swallowNextClick\\(\\);");
    }

    /** La guardia prova anche se stessa: la stesura di prima non si disarma. */
    @Test
    @DisplayName("la guardia rifiuta l'ascolto che resta armato fino al primo tocco")
    void theGuardRefusesTheOldSwallow() {
        String before = String.join("\n",
                "  function swallowNextClick() {",
                "    document.addEventListener('click', function (event) {",
                "      event.preventDefault();",
                "      event.stopPropagation();",
                "    }, { capture: true, once: true });",
                "  }");
        assertThat(disarms(function(before, "swallowNextClick"))).isFalse();
    }

    /**
     * Si toglie al {@code pointerdown} (in cattura, perché arrivi prima di chiunque lo fermi) e dopo
     * un tempo; e quando si toglie, si toglie il click.
     */
    private static boolean disarms(String swallow) {
        return Pattern.compile("addEventListener\\('pointerdown',\\s*\\w+,\\s*(?:true|\\{[^}]*capture: true)")
                        .matcher(swallow).find()
                && Pattern.compile("setTimeout\\(\\s*\\w+,").matcher(swallow).find()
                && Pattern.compile("removeEventListener\\('click',").matcher(swallow).find();
    }

    /** Il corpo della funzione, dal suo nome alla graffa che la chiude. */
    private static String function(String js, String name) {
        int start = js.indexOf("function " + name + "(");
        assertThat(start).as(name).isNotNegative();
        int open = js.indexOf('{', start);
        int depth = 0;
        for (int at = open; at < js.length(); at++) {
            char c = js.charAt(at);
            if (c == '{') {
                depth++;
            } else if (c == '}' && --depth == 0) {
                return js.substring(start, at + 1);
            }
        }
        return js.substring(start);
    }

    private static String withoutComments(String js) {
        return js.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)^\\s*//.*$", "");
    }
}
