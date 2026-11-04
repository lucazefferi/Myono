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
 * parlare»</i>, la vibrazione, l'icona a 1,2). Poi, provato sul telefono: <i>«metti in ritardo di un secondo di tocco prima di
 * avviare il microfono sennò anche solo passandoci sopra il dito si attiva inoltre se inizia a registrare ma sposto il dito,
 * annulla la registrazione ma al tempo stesso rende impossibile attivare le altre due icone»</i>, e le tessere più distanti,
 * ad arco, a 1,5.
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
        // Dal 04/11 il gesto è di tutta la barra: il dito catturato dalla barra, il «+» che apre subito.
        String down = g.substring(g.indexOf("barraSotto.addEventListener('pointerdown'"),
                g.indexOf("barraSotto.addEventListener('pointermove'"));
        assertThat(down).contains("casella.checked = true;").contains("barraSotto.setPointerCapture(event.pointerId);");
        assertThat(ScriptSource.function(g, "dove")).contains("document.elementFromPoint(event.clientX, event.clientY)");
        assertThat(ScriptSource.function(g, "scegli")).contains("tessera.classList.add('is-chosen');")
                .contains("window.hybrxTic();");
        // Il rilascio su una tessera la tocca; altrove chiude; il tocco veloce resta com'era.
        String end = ScriptSource.function(g, "fine");
        assertThat(end).contains("clicca(tessera);").contains("casella.checked = !g.eraAperta;")
                .contains("casella.checked = false;");
        assertThat(g).contains("barraSotto.addEventListener('pointercancel', (event) => fine(event, true));");
        // Il click della <label> dopo il gesto si mangia, e l'ascolto si disarma (src/main/resources/static/CLAUDE.md).
        assertThat(g).contains("event.preventDefault();").contains("mangiaClick = 0;");
    }

    @Test
    @DisplayName("il microfono si tiene premuto: ascolta dopo un secondo di dito fermo, manda al rilascio, lascia perdere spostandosi")
    void theMicIsHoldToTalk() throws IOException {
        String g = gesture();
        String choose = ScriptSource.function(g, "scegli");
        // Passandoci sopra partiva: ora un secondo di dito fermo, poi ascolta.
        int wait = choose.indexOf("window.setTimeout(");
        assertThat(wait).as("l'attesa prima di ascoltare").isPositive();
        assertThat(choose.indexOf("window.hybrxMicrofono.parla();")).isGreaterThan(wait);
        assertThat(choose.substring(wait)).contains("}, MICROFONO_MS);");
        assertThat(ScriptSource.code(ScriptSource.APP)).contains("const MICROFONO_MS = 1000;");
        assertThat(choose).contains("window.clearTimeout(gesto.attesa);").contains("window.hybrxMicrofono.lascia();");
        String end = ScriptSource.function(g, "fine");
        assertThat(end).contains("window.clearTimeout(g.attesa);").contains("if (g.parla) {")
                .contains("window.hybrxMicrofono.manda();");
        String code = ScriptSource.code(ScriptSource.APP);
        assertThat(code).contains("window.hybrxMicrofono = {").contains("parla: function ()")
                .contains("manda: function ()").contains("lascia: function ()");
    }

    /**
     * Annullata la dettatura spostando il dito, le altre due tessere non si sceglievano più: la fine dell'ascolto chiudeva la
     * barra sotto al dito. Finché il gesto è in corso, la barra non si chiude da sola.
     */
    @Test
    @DisplayName("durante il gesto la barra non si chiude da sola, nemmeno quando la dettatura finisce")
    void theBarStaysWhileTheFingerIsDown() throws IOException {
        String code = ScriptSource.code(ScriptSource.APP);
        int box = code.indexOf("const casella = document.getElementById('actions-toggle');");
        assertThat(ScriptSource.function(code.substring(box), "chiudi")).contains("|| gesto)");
    }

    @Test
    @DisplayName("il «+» non lascia scorrere la pagina, la tessera scelta è a 1,5, le tre dritte, in fila e distanziate")
    void theStylesheetHoldsThePage() throws IOException {
        Cascade css = Cascade.app();
        Winner touch = css.winner(Cascade.chain("html", "body", "nav.bottom-bar", "label.mic-fab.actions-fab"),
                "touch-action", Context.PHONE);
        assertThat(touch == null ? null : touch.value()).isEqualTo("none");
        String sheet = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8);
        assertThat(sheet).contains(".actions-bar > .mic-fab.is-chosen { scale: 1.5; }");
        // Dritte e alla stessa altezza di nuovo (02/11, Luca: «rimettile dritte», «microfono alto come le altre»).
        assertThat(sheet.replaceAll("(?s)/\\*.*?\\*/", "")).doesNotContain("rotate: -12deg").doesNotContain("rotate: 12deg")
                .doesNotContain(".actions-bar > .mic-fab:nth-child(2) { translate");
        Winner gap = css.winner(Cascade.chain("html", "body", "nav.actions-bar"), "gap", Context.PHONE);
        assertThat(gap == null ? null : gap.value()).isEqualTo("32px");
    }

    /**
     * <b>Tutta la barra</b> (04/11, Luca: «anche queste icone della barra principale abbiano logica di trascinamento e
     * attivazione al rilascio e anche loro devono ingrandirsi quando arrivate [...] spostando dito fuori si disattivano. Nel
     * momento in cui il dito passa sopra il più, si aprono le tre icone secondarie. Se il dito esce dal più lateralmente, si
     * richiudono»). Provato col dito vero (CDP) nel browser; qui le regole che lo tengono.
     */
    @Test
    @DisplayName("le icone della barra: non fanno scorrere, la scelta è a 1,5, il rilascio la tocca, il «+» apre e di lato richiude")
    void theWholeBarFollowsTheFinger() throws IOException {
        Cascade css = Cascade.app();
        Winner touch = css.winner(Cascade.chain("html", "body", "nav.bottom-bar", "a.bar-icon"), "touch-action", Context.PHONE);
        assertThat(touch == null ? null : touch.value()).isEqualTo("none");
        String sheet = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8);
        assertThat(sheet).contains(".bottom-bar > .bar-icon.is-chosen > svg { scale: 1.5; translate: 0 calc(-1 * var(--icona-alzata)); }");
        String g = gesture();
        assertThat(ScriptSource.function(g, "puntaIcona")).contains("icona.classList.add('is-chosen');")
                .contains("window.hybrxTic();");
        String follow = ScriptSource.function(g, "segui");
        assertThat(follow).contains("casella.checked = true;").contains("casella.checked = false;")
                .contains("(qui.icona || !qui.sopra)");
        assertThat(ScriptSource.function(g, "fine")).contains("clicca(qui.icona);");
    }
}
