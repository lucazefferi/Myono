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
        assertThat(layout).contains("<div class=\"pull-refresh\" th:if=\"${chrome}\" aria-hidden=\"true\">");
    }

    @Test
    @DisplayName("solo nell'app, ascolti passivi, e fermo quando un foglio è aperto")
    void onlyInTheAppAndNeverBlocking() throws IOException {
        String module = module();
        assertThat(module).contains("isNativePlatform()").contains("dialog[open]")
                .contains("touchAction").contains("window.scrollY > 0");
        assertThat(module.split("addEventListener\\('touch", -1).length - 1).as("quattro ascolti del tocco").isEqualTo(4);
        assertThat(module.split("\\{ passive: true \\}", -1).length - 1).as("tutti passivi").isEqualTo(4);
        assertThat(module).doesNotContain("preventDefault");
    }
}
