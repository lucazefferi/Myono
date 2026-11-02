package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.view.Cascade.Context;
import app.hybrx.view.Cascade.Winner;

/**
 * <b>Il gesto sul «+»</b> (02/11, Luca: <i>«premendo il più appaiono e lasciandolo scompaiono, mentre sono attive disattivo
 * scroll e utente può spostare il dito su una icona, questa si espande per segnalare che è selezionata e utente rilasciando
 * attiva l'icona come se la cliccasse»</i>; e alle domande: il tocco veloce come prima, <i>«Microfono tieni premuto per
 * parlare»</i>, la vibrazione, l'icona a 1,2).
 *
 * <p>Il gesto vero l'ha fatto il dito di Chromium (CDP, nel browser, a 402 e 360 punti): qui le regole che lo tengono in
 * piedi e i legami fra lo script, il foglio e il microfono.
 */
class TheHoldOnThePlusTest {

    private static String gesture() throws IOException {
        String code = ScriptSource.code(ScriptSource.APP);
        int from = code.indexOf("const piu = document.querySelector('label.actions-fab');");
        assertThat(from).as("il gesto sul «+»").isPositive();
        return code.substring(from, code.indexOf("})();", from));
    }

    @Test
    @DisplayName("il dito sul «+» apre subito e viene catturato; si sceglie con elementFromPoint; il click dopo si mangia")
    void theFingerChoosesWhileDown() throws IOException {
        String g = gesture();
        String down = g.substring(g.indexOf("piu.addEventListener('pointerdown'"), g.indexOf("piu.addEventListener('pointermove'"));
        assertThat(down).contains("casella.checked = true;").contains("piu.setPointerCapture(event.pointerId);");
        assertThat(ScriptSource.function(g, "sotto")).contains("document.elementFromPoint(event.clientX, event.clientY)");
        assertThat(ScriptSource.function(g, "scegli")).contains("tessera.classList.add('is-chosen');")
                .contains("window.hybrxTic();");
        // Il rilascio su una tessera la tocca; altrove chiude; il tocco veloce resta com'era.
        String end = ScriptSource.function(g, "fine");
        assertThat(end).contains("tessera.click();").contains("casella.checked = !g.eraAperta;")
                .contains("casella.checked = false;");
        assertThat(g).contains("piu.addEventListener('pointercancel', (event) => fine(event, true));");
        // Il click della <label> dopo il gesto si mangia, e l'ascolto si disarma (src/main/resources/static/CLAUDE.md).
        assertThat(g).contains("event.preventDefault();").contains("mangiaClick = 0;");
    }

    @Test
    @DisplayName("il microfono si tiene premuto: ascolta all'arrivo del dito, manda al rilascio, lascia perdere spostandosi")
    void theMicIsHoldToTalk() throws IOException {
        String g = gesture();
        assertThat(ScriptSource.function(g, "scegli")).contains("window.hybrxMicrofono.parla();")
                .contains("window.hybrxMicrofono.lascia();");
        assertThat(ScriptSource.function(g, "fine")).contains("window.hybrxMicrofono.manda();");
        String code = ScriptSource.code(ScriptSource.APP);
        assertThat(code).contains("window.hybrxMicrofono = {").contains("parla: function ()")
                .contains("manda: function ()").contains("lascia: function ()");
    }

    @Test
    @DisplayName("il «+» non lascia scorrere la pagina, e la tessera scelta è a 1,2")
    void theStylesheetHoldsThePage() throws IOException {
        Cascade css = Cascade.app();
        Winner touch = css.winner(Cascade.chain("html", "body", "nav.bottom-bar", "label.mic-fab.actions-fab"),
                "touch-action", Context.PHONE);
        assertThat(touch == null ? null : touch.value()).isEqualTo("none");
        String sheet = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8);
        assertThat(sheet).contains(".actions-bar > .mic-fab.is-chosen { scale: 1.2; }");
    }
}
