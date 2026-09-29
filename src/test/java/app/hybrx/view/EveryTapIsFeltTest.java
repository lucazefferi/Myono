package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Ogni bottone e ogni icona che si preme risponde al tocco: l'icona ruota di 15 gradi in un senso e nell'altro, due
 * volte di fila, senza cambiare forma, e dove il telefono lo sa fare c'e' una vibrazione leggerissima (Luca, 29/09:
 * <i>«l'icona non deve modificarsi nella forma ma mantenere forma identica e ruotare di 15 gradi in senso orario e 15
 * antiorario due volte di fila»</i>; prima erano gli angoli che oscillavano). Una regola per tutta l'applicazione: un
 * ascolto solo sul documento, e un foglio di stile solo.
 *
 * <p>Non si puo' provare qui che il telefono vibri, ne' che la rotazione «si veda»: si provano le cose che, tolte,
 * spengono la regola senza rompere niente - la classe che nessuno mette, la rotazione scritta su {@code transform}
 * (raddrizzerebbe il chevron delle pieghe), l'animazione con «riduci movimento», il tick di iOS che non ha piu' la sua
 * etichetta.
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
    @DisplayName("l'icona ruota di 15 gradi: orario, antiorario, orario, antiorario, e torna dritta")
    void theIconRotatesTwiceEachWay() throws IOException {
        String css = css();
        int at = css.indexOf("@keyframes tap-rotate");
        assertThat(at).as("l'animazione c'e'").isPositive();
        String keyframes = css.substring(at, css.indexOf("\n}", at));
        assertThat(keyframes).containsPattern("12\\.5%\\s*\\{\\s*rotate:\\s*15deg")
                .containsPattern("37\\.5%\\s*\\{\\s*rotate:\\s*-15deg")
                .containsPattern("62\\.5%\\s*\\{\\s*rotate:\\s*15deg")
                .containsPattern("87\\.5%\\s*\\{\\s*rotate:\\s*-15deg")
                .containsPattern("0%,\\s*100%\\s*\\{\\s*rotate:\\s*0deg")
                .as("la proprieta' `rotate`, indipendente: `transform` raddrizzerebbe il chevron delle pieghe")
                .doesNotContain("transform").doesNotContain("border-radius").doesNotContain("scale");
    }

    @Test
    @DisplayName("si anima solo se l'atleta non ha chiesto di ridurre il movimento, e solo l'icona del comando")
    void reducedMotionIsRespected() throws IOException {
        String css = css();
        int guard = css.indexOf("@media (prefers-reduced-motion: no-preference) {\n  .is-tapped .ico,");
        assertThat(guard).as("l'animazione sta dentro alla guardia").isPositive();
        String block = css.substring(guard, css.indexOf("\n}", guard));
        assertThat(block).contains(".is-tapped .ico,").contains(".is-tapped svg,")
                .contains(".is-tapped .meal-log-plus").contains(".is-tapped .session-detail-mark")
                .contains("animation: tap-rotate");
        assertThat(css.replaceAll("(?s)@media \\(prefers-reduced-motion: no-preference\\) \\{.*?\\n\\}", ""))
                .as("fuori dalla guardia nessuno anima l'icona").doesNotContain("animation: tap-rotate");
        assertThat(css).as("il comando stesso non cambia forma: nessuna regola anima `.is-tapped` nudo")
                .doesNotContainPattern("\\.is-tapped\\s*\\{[^}]*animation");
    }

    @Test
    @DisplayName("lo script mette la classe al pointerdown, la toglie a fine animazione e vibra sul click")
    void theScriptDoesItOnce() throws IOException {
        String js = js();
        assertThat(js).contains("addEventListener('pointerdown'").contains("classList.add('is-tapped')")
                .contains("event.animationName === 'tap-rotate'").contains("closest('.is-tapped')")
                .contains("classList.remove('is-tapped')").contains("addEventListener('click'");
        assertThat(js).as("in ordine: Capacitor, Android, iPhone")
                .contains("plugins.Haptics.impact").contains("navigator.vibrate(8)").contains("iosTick()");
        assertThat(js).as("l'interruttore del tick: un'etichetta nascosta con dentro `switch`, nella testata")
                .contains("input.setAttribute('switch', '')").contains("tickLabel.hidden = true")
                .contains("document.head.appendChild(tickLabel)").contains("tickLabel.click()");
        assertThat(js).as("la CSP blocca lo stile in linea").doesNotContain(".style");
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
