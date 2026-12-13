package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.view.Cascade.Context;
import app.myono.view.Cascade.Winner;

/**
 * <b>La barra in basso all'altezza di Instagram, che si stringe scorrendo in giù</b> (Luca, 02/11: <i>«mettila alla stessa
 * identica altezza»</i>, poi <i>«Annulla lo stile Instagram [...] lascia abbassamento e ridimensionamento durante
 * scroll»</i>), e <b>la barra delle azioni senza sfondo</b> (<i>«togli tutto lo sfondo e lascia solo le tre icone con
 * bordino color dettaglio»</i>, poi <i>«Bordo icone colore accento non dettaglio»</i>). Lo stile Instagram intero è sul ramo {@code barra-instagram}, da riprovare.
 *
 * <p>Lo scorrimento non si può fare qui: le misure le ha prese il browser (62 punti intera, 46 stretta, 21 dal fondo con la
 * zona sicura di iPhone 17), e questa prova tiene le regole che le danno e il legame fra lo script e il foglio.
 */
class TheBarShrinksWhenScrollingTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String css() throws IOException {
        return Files.readString(CSS, StandardCharsets.UTF_8);
    }

    /** Il corpo della regola che comincia con {@code selector} a inizio riga, fino alla sua graffa. */
    private static String rule(String css, String selector) {
        int at = css.indexOf("\n" + selector + " {");
        assertThat(at).as(selector).isGreaterThan(-1);
        return css.substring(at, css.indexOf('}', at));
    }

    @Test
    @DisplayName("21 punti dal fondo con la zona sicura di iPhone (34 - 13), otto senza; la barra delle azioni sopra di lei")
    void itSitsWhereInstagramsDoes() throws IOException {
        String css = css();
        assertThat(css).contains("--barra-giu: max(8px, calc(env(safe-area-inset-bottom, 0px) - 13px));");
        assertThat(rule(css, ".bottom-bar")).contains("bottom: calc(var(--barra-giu) + var(--viewport-bottom, 0px));");
        assertThat(rule(css, ".actions-bar"))
                .contains("bottom: calc(var(--barra-giu) + var(--viewport-bottom, 0px) + 62px + 12px);");
    }

    @Test
    @DisplayName("lo script mette is-small scorrendo in giù e la toglie scorrendo in su; il foglio la stringe, gradualmente")
    void itShrinksGradually() throws IOException {
        String code = ScriptSource.code(ScriptSource.APP);
        String scroll = ScriptSource.handler(code, "scroll", "is-small");
        assertThat(scroll).as("un gestore dello scorrimento che accende la classe")
                .contains("classList.toggle('is-small', passo > 0");
        assertThat(code).contains("document.querySelector('nav.bottom-bar')");

        String css = css();
        assertThat(rule(css, ".actions-toggle:not(:checked) ~ .bottom-bar.is-small"))
                .contains("width: calc(100% - 96px)").contains("padding: 4px 24px");
        assertThat(rule(css, ".actions-toggle:not(:checked) ~ .bottom-bar.is-small > .bar-icon"))
                .contains("width: 40px").contains("height: 36px");
        assertThat(rule(css, ".actions-toggle:not(:checked) ~ .bottom-bar.is-small > .mic-fab"))
                .contains("width: 48px").contains("height: 38px");
        // Graduale, con il vocabolario del movimento, e ferma con «riduci movimento».
        int transition = css.indexOf("\n.bottom-bar,\n.bottom-bar > .bar-icon,");
        assertThat(transition).isGreaterThan(-1);
        // Senza commenti: quello dentro la regola dice perche' non c'e' --ease-exit, e lo nomina.
        String moving = css.substring(transition, css.indexOf('}', transition)).replaceAll("(?s)/\\*.*?\\*/", "");
        // In uscita, non in entrata: la curva di --ease-exit parte piano e la barra sembrava aspettare (Luca, 02/11: «ridimensionamento
        // deve essere più immediato a partire ora ha un delay»). ease-out fa subito la maggior parte della corsa.
        assertThat(moving).contains("width var(--motion-in) ease-out").contains("height var(--motion-in) ease-out")
                .doesNotContain("ease-exit").doesNotContain("transform");
        assertThat(css.substring(transition)).contains(".bottom-bar .bar-follow-badge { transition: none; }");
    }

    // What sits on an icon shrinks with it (13/12, Luca: «le icone devono rimpicciolirsi in proporzione, anche pallino chat»):
    // the coach's dot and the followers' bubble by 20 on 24, and only the icon's own svg takes 20 pixels, not the bubble's.
    @Test
    void theDotAndTheBubbleShrinkWithTheIcons() throws IOException {
        String css = css();
        assertThat(css).contains(".actions-toggle:not(:checked) ~ .bottom-bar.is-small > .bar-icon > svg,")
                .doesNotContain(".bottom-bar.is-small > .bar-icon svg");
        assertThat(rule(css, ".actions-toggle:not(:checked) ~ .bottom-bar.is-small .bar-dot")).contains("scale: 0.83");
        assertThat(rule(css, ".actions-toggle:not(:checked) ~ .bottom-bar.is-small .bar-follow-badge")).contains("scale: 0.83");
    }

    @Test
    @DisplayName("il dito sulla barra ristretta la riporta intera (Luca, 05/11)")
    void theFingerOpensItBackUp() throws IOException {
        String code = ScriptSource.code(ScriptSource.APP);
        String tocco = ScriptSource.handler(code, "pointerdown", "is-small");
        assertThat(tocco).as("«Quando passo il dito sulla barra se era ridotta deve tornare alla dimensione normale»")
                .contains("classList.remove('is-small')");
    }

    @Test
    @DisplayName("la barra delle azioni è di vetro nero, e le tre tessere hanno il filo della barra in basso")
    void theActionsBarIsJustItsTiles() throws IOException {
        String css = css();
        // Un box scuro senza bordo colorato (02/11, Luca: «mettigli un box scuro di sfondo senza bordo»); dal 04/11 il vetro nero
        // della barra in basso, con il suo filo chiaro (la cattura del mock B), e mai il gradiente.
        String box = css.substring(css.indexOf("\n.actions-bar::before {"));
        box = box.substring(0, box.indexOf('}'));
        assertThat(box).contains("background: var(--glass-face);").contains("border: 1px solid var(--glass-edge);")
                .doesNotContain("gradient").doesNotContain("backdrop-filter");
        Winner border = Cascade.app().winner(Cascade.chain("html", "body", "nav.actions-bar", "a.mic-fab.actions-tile"),
                "border-color", Context.PHONE);
        // Il filo della barra in basso, steso sulle tre (Luca, 02/11: «Icone secondarie seguono gradiente della barra
        // principale»; prima nel dettaglio, poi nell'accento): il bordo vero trasparente, il gradiente sul ::before.
        assertThat(border == null ? null : border.value()).isEqualTo("transparent");
        String ring = css.substring(css.indexOf("\n.actions-bar > .mic-fab::before {"));
        ring = ring.substring(0, ring.indexOf('}'));
        assertThat(ring).contains("linear-gradient(100deg, var(--accent), color-mix(in srgb, var(--accent-2) 85%, var(--accent)))")
                .contains("background-size: 300% 100%;");
        assertThat(css).contains(".actions-bar > .mic-fab:nth-child(3)::before { background-position: 100% 0; }");
        // Lo stesso gradiente del filo della barra in basso: dal 04/11, senza script, la riga in fondo al vetro.
        assertThat(css).contains("linear-gradient(100deg, var(--accent), color-mix(in srgb, var(--accent-2) 85%, var(--accent))) bottom / 100% 1.5px no-repeat border-box");
    }
}
