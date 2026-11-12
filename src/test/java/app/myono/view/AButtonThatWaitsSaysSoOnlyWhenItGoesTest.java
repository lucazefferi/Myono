package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * L'attesa di un bottone solo - «Analizza» degli obiettivi, che legge con il modello - si accende solo quando il
 * modulo parte, e torna a riposo con «Indietro» (taglio 10, critica della pagina E11; verifiche del taglio 10, J1 e
 * J3, 27/09).
 *
 * <p>Qui non c'è un motore JavaScript, quindi è una scansione del sorgente: ma <b>stretta al gestore</b>, e con le
 * istruzioni intere. Le prove di prima cercavano parole sparse nel file: togliere la domanda di casa
 * ({@code myonoRefuses}) accendeva «sto leggendo» sotto un modulo che la validazione aveva fermato, e togliere il
 * ritorno a riposo lasciava l'attesa accesa tornando indietro - tutte e due verdi. Il resto lo guarda il controllo
 * col dito (skill controllo-ui).
 */
class AButtonThatWaitsSaysSoOnlyWhenItGoesTest {

    @Test
    @DisplayName("«Analizza»: l'attesa si accende dopo la domanda di casa, mai su un modulo fermato")
    void theWaitFollowsTheRefusal() throws IOException {
        String code = ScriptSource.code(ScriptSource.APP);
        String press = flat(ScriptSource.handler(code, "submit", "button.hasAttribute('data-waiting')"));
        assertThat(press).as("il gestore dell'attesa di un bottone").isNotEmpty();

        String refused = "if (window.myonoRefuses(event.target, button)) { return; }";
        String shown = "waiting.hidden = false;";
        assertThat(press).contains("var button = event.submitter;").contains(refused).contains(shown);
        assertThat(press.indexOf(refused)).as("la domanda prima dell'attesa").isLessThan(press.indexOf(shown));
    }

    @Test
    @DisplayName("tornando con «Indietro» l'attesa di un bottone torna nascosta")
    void theWaitGoesBackToRest() throws IOException {
        String code = ScriptSource.code(ScriptSource.APP);
        String back = flat(ScriptSource.handler(code, "pageshow", "data-send-once"));
        String buttons = "document.querySelectorAll('button[data-waiting]').forEach(function (button) { "
                + "var waiting = document.getElementById(button.getAttribute('data-waiting')); "
                + "if (waiting) { waiting.hidden = true; } });";
        assertThat(back).contains("if (!event.persisted) { return; }").contains(buttons);
    }

    private static String flat(String code) {
        return code.replaceAll("\\s+", " ");
    }
}
