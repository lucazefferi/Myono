package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Ogni bottone e ogni icona che si preme risponde al tocco: gli angoli oscillano a turno e, dove il telefono lo
 * sa fare, una vibrazione leggerissima (Luca, 29/09: <i>«quando l'utente clicca qualsiasi bottone o icona
 * interagibile questa deve fare una piccola animazione facendo oscillare gli angoli alternati; e' possibile un
 * feedback aptico con una leggerissima vibrazione?»</i>). Una regola per tutta l'applicazione: un ascolto solo sul
 * documento, e un foglio di stile solo.
 *
 * <p>Non si puo' provare qui che il telefono vibri, ne' che l'animazione «si veda»: si provano le cose che, tolte,
 * spengono la regola senza rompere niente - la classe che nessuno mette, il {@code transform} sulla barra in
 * basso, l'animazione con «riduci movimento», lo stile scritto in linea (la CSP lo blocca).
 */
class EveryTapIsFeltTest {

    private static String css() throws IOException {
        return Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
    }

    private static String js() throws IOException {
        String source = Files.readString(Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8);
        int start = source.indexOf("Il tocco si sente e si vede");
        assertThat(start).as("il blocco del tocco in app.js").isPositive();
        return source.substring(start).replaceAll("(?s)/\\*.*?\\*/", "");
    }

    @Test
    @DisplayName("l'animazione alterna gli angoli in diagonale, e non usa transform")
    void theCornersAlternate() throws IOException {
        String css = css();
        int at = css.indexOf("@keyframes tap-wobble");
        assertThat(at).as("l'animazione c'e'").isPositive();
        String keyframes = css.substring(at, css.indexOf("\n}", at));
        assertThat(keyframes).containsPattern("25%\\s*\\{\\s*border-radius:\\s*24px 7px 24px 7px")
                .containsPattern("55%\\s*\\{\\s*border-radius:\\s*7px 24px 7px 24px")
                .as("la barra in basso non vuole transform: qui si anima il raggio e basta")
                .doesNotContain("transform");
    }

    @Test
    @DisplayName("si anima solo se l'atleta non ha chiesto di ridurre il movimento, e i segni animano la loro tessera")
    void reducedMotionIsRespected() throws IOException {
        String css = css();
        int guard = css.indexOf("@media (prefers-reduced-motion: no-preference) {\n  .is-tapped,");
        assertThat(guard).as("l'animazione sta dentro alla guardia").isPositive();
        String block = css.substring(guard, css.indexOf("\n}", guard));
        assertThat(block).contains(".is-tapped,").contains(".orb-x.is-tapped::before")
                .contains(".page-top-sign.is-tapped::before").contains("animation: tap-wobble");
        assertThat(css.replaceAll("(?s)@media \\(prefers-reduced-motion: no-preference\\) \\{.*?\\n\\}", ""))
                .as("fuori dalla guardia nessuno anima la classe").doesNotContain("animation: tap-wobble");
    }

    @Test
    @DisplayName("lo script mette la classe al pointerdown, la toglie a fine animazione e vibra sul click")
    void theScriptDoesItOnce() throws IOException {
        String js = js();
        assertThat(js).contains("addEventListener('pointerdown'").contains("classList.add('is-tapped')")
                .contains("event.animationName === 'tap-wobble'").contains("classList.remove('is-tapped')")
                .contains("navigator.vibrate(8)").contains("addEventListener('click'");
        assertThat(js).as("la CSP blocca lo stile in linea: l'interruttore si nasconde con una classe")
                .doesNotContain(".style").contains("haptic-switch");
        assertThat(css()).contains(".haptic-switch {");
        assertThat(js).as("un ascolto per bottone si perderebbe a ogni scambio HTMX")
                .doesNotContain("querySelectorAll('button");
    }

    @Test
    @DisplayName("sono bottoni: i bottoni, i comandi a forma di bottone, i segni, le frecce, le pieghe e i fogli")
    void whatCountsAsAButton() throws IOException {
        String js = js();
        int from = js.indexOf("var TAPPABLE");
        String selector = js.substring(from, js.indexOf(';', from));
        assertThat(selector).contains("button,").contains(".btn").contains("summary").contains(".orb-x")
                .contains(".page-top-sign").contains(".week-nav").contains(".mic-fab").contains(".bottom-bar a")
                .contains("[data-sheet-open]").contains("[data-sheet-close]")
                .as("le righe degli elenchi e i campi non sono bottoni")
                .doesNotContain("record-tile").doesNotContain("input");
    }
}
