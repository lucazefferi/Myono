package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>«Come sto andando finora?» interrotta va a riprendere la risposta</b> (02/11). Luca, sull'iPhone: <i>«Icona si legge
 * male e sta scrivendo all'infinito poi si blocca da solo»</i>. Il telefono aveva chiuso la richiesta a 16 secondi (un 499,
 * l'app in secondo piano), e il server l'aveva finita a 20: risposta scritta, pagata, mai arrivata.
 *
 * <p>app.js («Una domanda al coach di un riquadro che si interrompe») tiene accesa l'attesa e, tornata l'app in vista e non
 * prima di trenta secondi dalla domanda, la chiede di nuovo con {@code auto=true}, che rimanda quella salvata senza pagarla.
 * Il recupero l'ha visto il browser (una richiesta interrotta, l'attesa accesa, la ripresa a trenta secondi); qui si tengono
 * legati i due lati: il pattern dello script riconosce il modulo che la home disegna. E l'icona del foglio ritaglia con il
 * colore della tessera.
 */
class AnInterruptedAskComesBackTest {

    @Test
    @DisplayName("lo script riconosce la domanda che la home disegna, e la riprende con auto=true")
    void theScriptKnowsTheAsk() throws Exception {
        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8);
        Matcher regex = Pattern.compile("&& /(\\^\\\\/dashboard.*?\\$)/\\.test\\(modulo").matcher(js);
        assertThat(regex.find()).as("il pattern della domanda nello script").isTrue();
        Pattern ask = Pattern.compile(regex.group(1).replace("\\/", "/"));

        String home = new HomePages().render(Map.of());
        Matcher form = Pattern.compile("<form[^>]*hx-post=\"(/dashboard/comment/nutrition)\"[^>]*>").matcher(home);
        assertThat(form.find()).as("la domanda sulla home").isTrue();
        assertThat(ask.matcher(form.group(1)).matches()).as("e lo script la riconosce").isTrue();
        assertThat(form.group(0)).contains("hx-indicator=\"#closing-nutrition\"").contains("hx-target=\"#comment-nutrition\"");

        assertThat(js).contains("modulo.getAttribute('hx-post') + '?auto=true'").contains("var RIPRENDI_MS = 30000;");
    }

    @Test
    @DisplayName("sulla tessera il foglio dell'attesa ritaglia con il colore della tessera")
    void theSheetIsCutWithTheTileColour() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8);
        assertThat(css).contains(".nutrition-actions .nutrition-ask .waiting-sheet { --wait-cut: var(--accent-2); }")
;
        String tile = css.substring(css.indexOf(".nutrition-actions > .nutrition-ask {\n"));
        assertThat(tile.substring(0, tile.indexOf('}'))).as("la tessera è nel colore di dettaglio")
                .contains("background: var(--accent-2);");
    }
}
