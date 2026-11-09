package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Tirare giù per aggiornare</b> (Luca, 22/10: <i>«scorrendo in basso la schermata si attiva l'icona del cerchio che si
 * carica per refreshare»</i>).
 *
 * <p>Tre regole che non si vedono provandolo una volta, e che la prova tiene: il cerchio c'è solo dove c'è la barra in
 * alto (la corsa dal vivo, a schermo intero, non si ricarica a metà); lo accende solo l'app (il browser del telefono ha
 * il suo, e due tiri sarebbero due ricaricamenti); e gli ascolti sono passivi, cioè non fermano mai lo scorrimento della
 * pagina. Il gesto vero è stato guardato col dito (CDP) a 360 e 390: tiro a metà, pieno, ricaricamento; nel browser
 * nessun effetto.
 */
class PullToRefreshTest {

    private static final Path LAYOUT = Path.of("src/main/resources/templates/layout.html");
    private static final Path SCRIPT = Path.of("src/main/resources/static/js/app.js");

    private static String module() throws IOException {
        String js = Files.readString(SCRIPT, StandardCharsets.UTF_8);
        int start = js.indexOf(" * Tirare giu' per aggiornare.");
        assertThat(start).as("il modulo c'è").isPositive();
        int end = js.indexOf("})();", start);
        return js.substring(start, end);
    }

    @Test
    @DisplayName("il cerchio sta nel layout solo con la barra in alto, e non si legge ad alta voce")
    void onlyWhereTheBarIs() throws IOException {
        String layout = Files.readString(LAYOUT, StandardCharsets.UTF_8);
        // Dal 09/11 anche fuori dall'app: la webapp installata non ha il «tira per aggiornare» del browser. Lo accende lo script.
        assertThat(layout).contains("<div class=\"pull-refresh\" th:if=\"${chrome == true}\" aria-hidden=\"true\">");
    }

    @Test
    @DisplayName("solo nell'app e nella webapp installata, ascolti passivi, e fermo quando un foglio è aperto")
    void onlyInTheAppAndNeverBlocking() throws IOException {
        String module = module();
        assertThat(module).contains("isNativePlatform()").contains("(display-mode: standalone)")
                .contains("navigator.standalone === true").contains("dialog[open]")
                .contains("touchAction").contains("window.scrollY > 0");
        assertThat(module.split("addEventListener\\('touch", -1).length - 1).as("quattro ascolti del tocco").isEqualTo(4);
        assertThat(module.split("\\{ passive: true \\}", -1).length - 1).as("tutti passivi").isEqualTo(4);
        assertThat(module).doesNotContain("preventDefault");
    }

    /**
     * Revisione del 22/10: il ricaricamento buttava un carico scritto e non uscito dal campo, il timer del recupero, le
     * foto in partenza e la risposta della chat in arrivo; e partiva trascinando lo sfondo scuro del menu per chiuderlo.
     */
    @Test
    @DisplayName("non parte sopra a un lavoro non finito, ne' con il menu aperto")
    void notOverUnfinishedWork() throws IOException {
        String module = module();
        assertThat(module).as("un campo in cui si sta scrivendo").contains("document.activeElement");
        assertThat(module).as("una richiesta in volo: salvataggi, chat, foto una alla volta").contains("'.htmx-request'");
        assertThat(module).as("il recupero che conta").contains("[data-rest-timer]:not([hidden])");
        assertThat(module).as("il menu, e il suo sfondo").contains("getElementById('menu-toggle')").contains(".menu-scrim");
        assertThat(listener(module, "touchstart")).as("guardato quando il dito tocca").contains("lavoroInCorso()");
    }

    /** Un secondo dito a meta' tiro lasciava il cerchio appeso: nessuna uscita dal gesto lo lascia giu'. */
    @Test
    @DisplayName("un secondo dito, o un dito alzato dei due, toglie il cerchio")
    void aSecondFingerTakesTheCircleAway() throws IOException {
        String module = module();
        assertThat(listener(module, "touchstart").strip()).as("ogni tocco nuovo chiude il tiro di prima")
                .startsWith("// Prima di tutto").contains("lascia();\n");
        assertThat(listener(module, "touchmove")).contains("if (event.touches.length !== 1) { lascia(); return; }");
        assertThat(listener(module, "touchend")).contains("event.touches.length > 0) { lascia(); return; }");
    }

    /** Gli stili di tutta la catena si misurano al primo movimento verso il basso, non a ogni tocco in cima. */
    @Test
    @DisplayName("la catena degli elementi si misura al primo tiro, non al tocco")
    void theChainIsMeasuredOnTheFirstPull() throws IOException {
        String module = module();
        assertThat(listener(module, "touchstart")).doesNotContain("haGiaUnLavoro(");
        assertThat(listener(module, "touchmove")).contains("haGiaUnLavoro(bersaglio)");
    }

    /** Per elenco di quello che lascia scorrere in verticale, non dei due valori che lo vietavano. */
    @Test
    @DisplayName("un elemento che non scorre in verticale non arma il ricaricamento, comunque sia scritto")
    void onlyWhereThePageScrollsVertically() throws IOException {
        String module = module();
        assertThat(module).doesNotContain("=== 'pan-x'").doesNotContain("tocco === 'none'")
                .contains("scorreInVerticale(window.getComputedStyle(nodo).touchAction)");
    }

    /** «Riduci movimento» ferma anche la risalita, non solo la rotazione: la regola del movimento della casa. */
    @Test
    @DisplayName("con «riduci movimento» il cerchio non si anima")
    void reducedMotionStopsTheCircle() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8);
        int at = css.indexOf(".pull-refresh.is-refreshing svg { animation: none; }");
        assertThat(at).isPositive();
        String block = css.substring(css.lastIndexOf("@media (prefers-reduced-motion: reduce)", at), at);
        assertThat(block).contains(".pull-refresh { transition: none; }");
    }

    /** Ogni funzione del modulo dice a cosa serve: la regola della casa (revisione del 22/10). */
    @Test
    @DisplayName("ogni funzione del modulo ha il suo commento")
    void everyFunctionSaysWhatItIsFor() throws IOException {
        String module = module();
        java.util.regex.Matcher function = java.util.regex.Pattern.compile("\\n\\s*function (\\w+)\\(").matcher(module);
        int seen = 0;
        while (function.find()) {
            String before = module.substring(0, function.start()).stripTrailing();
            assertThat(before).as(function.group(1) + " senza commento").endsWith("*/");
            seen++;
        }
        assertThat(seen).as("le funzioni si trovano davvero").isGreaterThanOrEqualTo(6);
    }

    /** Il corpo dell'ascolto di un evento del tocco, fino alla sua chiusura. */
    private static String listener(String module, String event) {
        int start = module.indexOf("addEventListener('" + event + "', function");
        assertThat(start).as(event).isPositive();
        int body = module.indexOf('{', start) + 1;
        return module.substring(body, module.indexOf("}, { passive: true });", body));
    }
}
