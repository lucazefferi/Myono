package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>La barra in basso è di vetro nero, e il filo colorato corre solo in basso</b> (Luca, 04/11, con la cattura del mock B:
 * «La barra Liquid Glass usa questa», «la linea solo bassa», «Le icone dentro al barra senza glow, linea colorata si»).
 *
 * <p>Fatti del sorgente, e solo quelli: il gettone del vetro usato dalle due barre, il filo che non chiude il contorno, e
 * l'alone sotto le icone che non c'è più. Come si vede lo dicono le catture. <b>Dal 02/12 la barra in basso ha la sua faccia</b>
 * (DA-FARE §117 B, Luca: «la barra Liquid Glass solo quella che la contiene, stesso colore scuro»): lo stesso nero, con un
 * riflesso in alto e il bordo più acceso; e la barra piega con una lente quello che scorre sotto, o lo sfoca dove la lente non
 * si disegna (DECISIONI 2026-12-02 (6)). In Vetro la barra sono due capsule, e il vetro sta dietro a ognuna (28/12).
 */
class TheBarIsBlackGlassTest {

    private static String read(String path) throws IOException {
        return Files.readString(Path.of(path), StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    private static String rule(String css, String selector) {
        String from = css.substring(css.indexOf("\n" + selector + " {"));
        return from.substring(0, from.indexOf("\n}")).replaceAll("(?s)/\\*.*?\\*/", "");
    }

    @Test
    @DisplayName("le due barre hanno lo stesso nero, e la barra in basso la sua faccia di vetro con la sola sfocatura")
    void bothBarsAreTheSameGlass() throws IOException {
        String css = read("src/main/resources/static/css/app.css");
        assertThat(css).contains("--glass-face: linear-gradient(").contains("rgb(0 0 0 / .66) padding-box;");
        assertThat(rule(css, ".actions-bar::before")).contains("var(--glass-face)")
                .contains("border: 1px solid var(--glass-edge);").contains("box-shadow: var(--glass-shadow);")
                .doesNotContain("backdrop-filter");
        assertThat(rule(css, ".bottom-bar::before")).as("lo stesso nero, sotto il riflesso").contains("    var(--glass-face);")
                .contains("border: 1px solid var(--bar-glass-edge);").contains("box-shadow: var(--bar-glass-shadow);")
                .contains("var(--bar-glass-face);").as("il vetro vero è sulla barra, non qui: la barra è una radice dello sfondo")
                .doesNotContain("backdrop-filter");
        assertThat(css).contains(".bottom-bar.has-wave::before { background: var(--bar-glass-face); }");
    }

    @Test
    @DisplayName("la lente del vetro liquido: il filtro nel guscio, la regola che lo nomina, la mappa, e chi la accende")
    void theLiquidGlassIsWiredOnBothSides() throws IOException {
        String layout = read("src/main/resources/templates/layout.html");
        String css = read("src/main/resources/static/css/app.css");
        String js = read("src/main/resources/static/js/app.js");
        assertThat(layout).contains("<filter id=\"vetro-liquido\"").contains("th:href=\"@{/img/vetro-liquido-mappa.png}\"")
                .contains("<feDisplacementMap in=\"SourceGraphic\" in2=\"mappa\"");
        assertThat(Path.of("src/main/resources/static/img/vetro-liquido-mappa.png")).exists();
        assertThat(rule(css, ".has-liquid-glass .bottom-bar")).contains("backdrop-filter: var(--bar-behind, url(#vetro-liquido)");
        assertThat(rule(css, ".bottom-bar")).as("sulla barra, con la sfocatura dove la lente non si disegna")
                .contains("border-radius: 18px;").contains("backdrop-filter: var(--bar-behind, blur(");
        assertThat(js).contains("classList.add('has-liquid-glass')");
    }

    /**
     * The capsules of Vetro, from the 22/12 cut of the bar in two, had no glass at all: the pane of the whole bar was off, and nothing
     * took its place (28/12: «Rimetti effetto vetro con distorsione dietro»).
     */
    @Test
    @DisplayName("in Vetro ogni capsula ha il suo vetro: accanto alla barra e non dentro, con le sue misure, e se ne va con lei")
    void eachCapsuleOfVetroHasItsGlass() throws IOException {
        String layout = read("src/main/resources/templates/layout.html");
        String css = read("src/main/resources/static/css/app.css");
        int bar = layout.indexOf("<nav class=\"bottom-bar\"");
        String after = layout.substring(layout.indexOf("</nav>", bar), layout.indexOf("<nav class=\"actions-bar\""));
        assertThat(after).as("after the bar: inside it, a blur sees nothing behind")
                .contains("<i class=\"bar-glass only-vetro\" aria-hidden=\"true\"></i>")
                .contains("<i class=\"bar-glass is-right only-vetro\" aria-hidden=\"true\"></i>");
        assertThat(layout).contains("<filter id=\"vetro-capsula\"").contains("th:href=\"@{/img/vetro-capsula-mappa.png}\"")
                .contains("<feDisplacementMap in=\"SourceGraphic\" in2=\"capsula\"");
        assertThat(Path.of("src/main/resources/static/img/vetro-capsula-mappa.png")).exists();

        String pane = rule(css, ".bar-glass");
        String capsules = rule(css, ":root[data-style=\"galassia\"] .bottom-bar");
        String small = rule(css, ":root[data-style=\"galassia\"] .actions-toggle:not(:checked) ~ .bottom-bar.is-small");
        String smallPane = css.substring(css.indexOf("\n.actions-toggle:not(:checked) ~ .bottom-bar.is-small ~ .bar-glass {"));
        smallPane = smallPane.substring(0, smallPane.indexOf("}"));
        for (String measure : List.of("--bar-h", "--disc")) {
            assertThat(value(pane, measure)).as(measure).isEqualTo(value(capsules, measure));
            assertThat(value(smallPane, measure)).as(measure + ", small").isEqualTo(value(small, measure));
        }
        assertThat(value(pane, "--bar-w")).isEqualTo("min(" + inside(value(capsules, "width")) + ", 460px)");
        assertThat(value(smallPane, "--bar-w")).isEqualTo("min(" + inside(value(small, "width")) + ", 460px)");
        assertThat(pane).contains("pointer-events: none;");
        assertThat(css).as("it goes away with the bar: keyboard, typing, the wait of the coach")
                .contains("html.keyboard-open .bar-glass,").contains("html.is-typing .bar-glass,")
                .contains("body:has(.ai-summary-box.is-asking) :is(.bottom-bar, .bar-glass) { visibility: hidden; }");
    }

    private static String value(String rule, String property) {
        String from = rule.substring(rule.indexOf(" " + property + ": ") + property.length() + 3);
        return from.substring(0, from.indexOf(";"));
    }

    private static String inside(String calc) {
        return calc.substring("calc(".length(), calc.length() - 1);
    }

    @Test
    @DisplayName("il filo è il bordo basso soltanto, con i capi che sfumano, e nessun alone sotto le icone")
    void theLineRunsOnlyAlongTheBottom() throws IOException {
        String js = read("src/main/resources/static/js/app.js");
        String wave = js.substring(js.indexOf(" * Il filo della barra in basso, con la campana"));
        wave = wave.substring(0, wave.indexOf("window.myonoOnda"));
        String path = wave.substring(wave.indexOf("function tracciato("), wave.indexOf("function disegna("));
        assertThat(path).as("non chiude il contorno, e non sale sui lati").doesNotContain(" Z'").doesNotContain("' A'");
        assertThat(wave).as("i capi trasparenti").contains("[[0, 'a', 0], [0.14, 'a', 1], [0.86, 'b', 1], [1, 'b', 0]]");
        assertThat(wave).as("niente alone sotto la cima").doesNotContain("radialGradient").doesNotContain("ellipse");
        assertThat(read("src/main/resources/static/css/app.css")).doesNotContain(".bar-wave-glow");
    }
}
