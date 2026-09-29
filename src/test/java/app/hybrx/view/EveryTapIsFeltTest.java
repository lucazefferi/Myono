package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Ogni comando che si preme ruota di 15 gradi in un senso e nell'altro, due volte di fila, e ruota anche il riquadro
 * che lo contiene, sovrapponendosi un istante ai vicini; e dove il telefono lo sa fare c'e' una vibrazione
 * leggerissima (Luca, 29/09: <i>«qualsiasi sezione interagibile deve ruotare e deve ruotare anche il box/riquadro che la
 * contiene, anche sovrapponendosi momentaneamente alle altre, tanto poi torna a posto»</i>). Una regola per tutta
 * l'applicazione: un ascolto solo sul documento, e un foglio di stile solo.
 *
 * <p>Non si puo' provare qui che il telefono vibri, ne' che la rotazione «si veda»: si provano le cose che, tolte,
 * spengono la regola senza rompere niente - la classe che nessuno mette, la rotazione scritta su {@code transform}
 * (raddrizzerebbe il chevron delle pieghe), l'animazione con «riduci movimento», la barra in basso che diventa un
 * riquadro che ruota, il plugin di Capacitor che si prende il tocco senza farlo vibrare.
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
    @DisplayName("le scritte e i riquadri ruotano di 7,5 gradi, le icone di 15")
    void biggerThingsRotateHalfAsMuch() throws IOException {
        String css = css();
        int at = css.indexOf("@keyframes tap-rotate-soft");
        assertThat(at).as("l'animazione delle cose grandi c'e'").isPositive();
        String keyframes = css.substring(at, css.indexOf("\n}", at));
        assertThat(keyframes).contains("rotate: 7.5deg").contains("rotate: -7.5deg").doesNotContain("15deg")
                .doesNotContain("transform");
        assertThat(css).contains(".is-tapped { animation: tap-rotate .5s ease-in-out; }")
                .containsPattern("\\.is-tapped-soft,\\s*\\.is-tapped-box \\{ animation: tap-rotate-soft");
        String js = js();
        assertThat(js).contains("isIcon(el) ? ['is-tapped'] : ['is-tapped', 'is-tapped-soft']")
                .contains("var ICON_MAX = 64;").contains(".bottom-bar a, .mic-fab");
    }

    @Test
    @DisplayName("si anima solo se l'atleta non ha chiesto di ridurre il movimento: il comando e il suo riquadro")
    void reducedMotionIsRespected() throws IOException {
        String css = css();
        int guard = css.indexOf("@media (prefers-reduced-motion: no-preference) {\n  .is-tapped {");
        assertThat(guard).as("l'animazione sta dentro alla guardia").isPositive();
        String block = css.substring(guard, css.indexOf("\n}", guard));
        assertThat(block).contains(".is-tapped {").contains(".is-tapped-box").contains("animation: tap-rotate");
        assertThat(css.replaceAll("(?s)@media \\(prefers-reduced-motion: no-preference\\) \\{.*?\\n\\}", ""))
                .as("fuori dalla guardia nessuno anima niente").doesNotContain("animation: tap-rotate");
        assertThat(css).as("il riquadro sale sopra ai vicini, e prende un position solo se non ne ha").contains(".is-tapped-box { z-index: 4; }")
                .contains(".is-tapped-box.is-tapped-static { position: relative; }");
    }

    @Test
    @DisplayName("lo script mette le classi al pointerdown, le toglie a fine animazione e vibra sul click")
    void theScriptDoesItOnce() throws IOException {
        String js = js();
        assertThat(js).contains("addEventListener('pointerdown'").contains("'is-tapped'").contains("'is-tapped-box'")
                .contains("event.animationName === 'tap-rotate'").contains("addEventListener('click'");
        assertThat(js).as("la barra in basso non e' mai un riquadro che ruota: di transform non ne vuole")
                .contains("var NOT_A_BOX = '.bottom-bar,").contains("dialog");
        assertThat(js).as("un riquadro molto grande non ruota: solo la scritta (la carta «Ultima sessione» girata intera)")
                .contains("var MAX_BOX_HEIGHT = 260;").contains("getBoundingClientRect().height > MAX_BOX_HEIGHT ? null : node");
        assertThat(js).as("niente resta girato: un timer di sicurezza e la pagina che torna dalla cache")
                .contains("var SAFETY_MS = 800;").contains("addEventListener('pageshow'");
        assertThat(js).as("le voci del menu laterale non ruotano, e nemmeno il pannello che le contiene")
                .contains("var NEVER_ROTATES = '.menu-panel';").contains("el.closest(NEVER_ROTATES)");
        assertThat(js).as("in ordine: Capacitor (solo se c'e' davvero), Android, iPhone")
                .contains("cap.isPluginAvailable('Haptics')").contains("navigator.vibrate(8)").contains("iosTick()")
                .contains("done.catch(iosTick)");
        assertThat(js).as("l'interruttore del tick: un'etichetta nascosta con dentro `switch`, nella testata")
                .contains("input.setAttribute('switch', '')").contains("tickLabel.hidden = true")
                .contains("document.head.appendChild(tickLabel)").contains("tickLabel.click()");
        assertThat(js).as("la CSP blocca lo stile in linea").doesNotContain(".style");
        assertThat(js).as("un ascolto per bottone si perderebbe a ogni scambio HTMX")
                .doesNotContain("querySelectorAll('button");
    }

    @Test
    @DisplayName("sono comandi: i bottoni, i segni, le frecce, le pieghe, i fogli e le righe che aprono qualcosa")
    void whatCountsAsAButton() throws IOException {
        String js = js();
        int from = js.indexOf("var TAPPABLE");
        String selector = js.substring(from, js.indexOf(';', from));
        assertThat(selector).contains("button,").contains(".btn").contains("summary").contains(".orb-x")
                .contains(".page-top-sign").contains(".week-nav").contains(".mic-fab").contains(".bottom-bar a")
                .contains("[data-sheet-open]").contains("[data-sheet-close]")
                .contains("a.record-open").as("i campi non sono comandi").doesNotContain("input");
    }
}
