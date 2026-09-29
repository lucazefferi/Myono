package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Ogni comando che si preme fa un piccolo battito - si stringe all'80% e torna intero - e con lui il riquadro che lo
 * contiene; e dove il telefono lo sa fare c'e' una vibrazione leggerissima (Luca, 29/09: <i>«sostituisci la rotazione degli
 * elementi cliccabili con un piccolo battito tipo contrazione (diminuzione delle proporzioni del 20% e torno a proporzioni
 * originali)»</i>; prima ruotavano). Una regola per tutta l'applicazione: un ascolto solo sul documento, e un foglio di
 * stile solo.
 *
 * <p>Non si puo' provare qui che il telefono vibri, ne' che il battito «si veda»: si provano le cose che, tolte, spengono
 * la regola senza rompere niente - la classe che nessuno mette, il battito scritto su {@code transform} (raddrizzerebbe il
 * chevron delle pieghe), l'animazione con «riduci movimento», la barra in basso o il menu che battono, il plugin di
 * Capacitor che si prende il tocco senza farlo vibrare, la rotazione che ricompare.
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
    @DisplayName("l'icona si stringe del 20%, la scritta e il riquadro del 10%, con la proprieta' scale e non transform")
    void theBeatIsTwentyForIconsAndTenForTheRest() throws IOException {
        String css = css();
        int at = css.indexOf("@keyframes tap-beat {");
        assertThat(at).as("il battito dell'icona c'e'").isPositive();
        assertThat(css.substring(at, css.indexOf("\n}", at)))
                .containsPattern("0%,\\s*100%\\s*\\{\\s*scale:\\s*1;").containsPattern("40%\\s*\\{\\s*scale:\\s*\\.8;")
                .as("la proprieta' `scale`, indipendente: `transform` raddrizzerebbe il chevron delle pieghe")
                .doesNotContain("transform").doesNotContain("rotate");
        int soft = css.indexOf("@keyframes tap-beat-soft {");
        assertThat(soft).as("il battito piu' lieve c'e'").isPositive();
        assertThat(css.substring(soft, css.indexOf("\n}", soft))).containsPattern("40%\\s*\\{\\s*scale:\\s*\\.9;")
                .doesNotContain("transform");
        assertThat(css).as("la rotazione non c'e' piu'").doesNotContain("tap-rotate").doesNotContain("is-tapped-soft")
                .doesNotContain("is-tapped-static");
    }

    @Test
    @DisplayName("si anima solo se l'atleta non ha chiesto di ridurre il movimento: l'icona, il comando e il riquadro")
    void reducedMotionIsRespected() throws IOException {
        String css = css();
        int guard = css.indexOf("@media (prefers-reduced-motion: no-preference) {\n  .is-tapped-icon {");
        assertThat(guard).as("l'animazione sta dentro alla guardia").isPositive();
        String block = css.substring(guard, css.indexOf("\n}", guard));
        assertThat(block).contains(".is-tapped-icon { animation: tap-beat ")
                .contains(".is-tapped,").contains(".is-tapped-box { animation: tap-beat-soft ");
        assertThat(css.replaceAll("(?s)@media \\(prefers-reduced-motion: no-preference\\) \\{.*?\\n\\}", ""))
                .as("fuori dalla guardia nessuno anima niente").doesNotContain("animation: tap-beat");
    }

    @Test
    @DisplayName("lo script mette le classi al pointerdown, le toglie a fine animazione e vibra sul click")
    void theScriptDoesItOnce() throws IOException {
        String js = js();
        assertThat(js).contains("addEventListener('pointerdown'").contains("'is-tapped'").contains("'is-tapped-box'")
                .contains("event.animationName === 'tap-beat'").contains("event.animationName === 'tap-beat-soft'")
                .contains("addEventListener('click'");
        assertThat(js).as("toccata l'icona si stringe lei sola, del 20%: non la scritta accanto ne' il riquadro")
                .contains("var ICON = 'svg, .ico,").contains("restart(icon, 'is-tapped-icon');")
                .contains("if (icon && el.contains(icon))").contains("if (isIconControl(el))");
        assertThat(js).as("niente resta a meta': un timer di sicurezza e la pagina che torna dalla cache")
                .contains("var SAFETY_MS = 800;").contains("addEventListener('pageshow'");
        assertThat(js).as("le voci del menu laterale non battono, e nemmeno il pannello che le contiene")
                .contains("var NEVER_MOVES = '.menu-panel';").contains("el.closest(NEVER_MOVES)");
        assertThat(js).as("un riquadro molto grande non batte: solo il comando (la carta «Ultima sessione» intera)")
                .contains("var MAX_BOX_HEIGHT = 260;").contains("getBoundingClientRect().height > MAX_BOX_HEIGHT ? null : node");
        assertThat(js).as("la barra in basso non e' mai un riquadro che batte: di transform non ne vuole")
                .contains("var NOT_A_BOX = '.bottom-bar,").contains("dialog");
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
