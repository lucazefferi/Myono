package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La serie fatta nel tracker e' nel colore di dettaglio (Luca, 19/10, cerchiando le caselle e le spunte delle due serie
 * fatte: <i>«Le spunte e le caselle falle color dettaglio»</i>): la spunta piena in {@code --accent-2} con l'inchiostro
 * del fondo, come «Come sto andando finora?», le caselle e il numero della serie tinti di {@code --accent-2-text}. Erano
 * nell'accento, lo stesso colore dei comandi ancora da premere.
 *
 * <p>Le regole si leggono qui una per una, ristrette al loro blocco: la spunta e' scelta per il valore di
 * {@code aria-pressed}, che {@link Cascade} non sa valutare. Che nessuna regola scritta dopo le batta l'ha misurato il
 * browser, sul colore calcolato, nelle cinque tavolozze ({@code docs/DECISIONI.md}, 2026-10-19 (6)).
 */
class ADoneSetWearsTheDetailColourTest {

    private static String rule(String header) throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
        int from = css.indexOf(header);
        assertThat(from).as("la regola " + header.trim() + " esiste").isNotNegative();
        return css.substring(from, css.indexOf('}', from) + 1);
    }

    @Test
    @DisplayName("la spunta accesa e' piena nel dettaglio, con l'inchiostro del fondo, e il suo anello pure")
    void theTickIsDetail() throws IOException {
        assertThat(rule(".plan-tick[aria-pressed=\"true\"] {")).contains("--solid: var(--accent-2);")
                .contains("border-color: var(--accent-2-text);").contains("color: var(--bg);")
                .doesNotContain("var(--accent)").doesNotContain("--glow-accent");
        assertThat(rule(".plan-tick.is-just-ticked::after {")).contains("var(--accent-2)");
    }

    @Test
    @DisplayName("le caselle e il numero della serie fatta sono tinti di dettaglio")
    void theBoxesAreDetail() throws IOException {
        assertThat(rule(".session-cell.is-done input.session-box {")).contains("var(--accent-2-text)")
                .doesNotContain("var(--accent-text)");
        assertThat(rule(".session-row-n.is-done {")).contains("var(--accent-2-text)");
    }
}
