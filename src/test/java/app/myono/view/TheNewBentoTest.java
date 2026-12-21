package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>The new Bento (15/12, Luca: «galassia rimane uguale a ora, bento diventa il galassia di questo mockup»)</b>, asked
 * of the cascade: what only Bento draws is hidden in Galassia, the condition stands over the numbers in Bento and beside
 * them in Galassia, and the tabs of Bento are apart while those of Galassia overlap.
 */
class TheNewBentoTest {

    private static final Cascade.Context PHONE = new Cascade.Context(390, true, false);

    private static List<Cascade.El> in(String style, String... chain) {
        String[] all = new String[chain.length + 1];
        all[0] = "html[data-style=" + style + "]";
        System.arraycopy(chain, 0, all, 1, chain.length);
        return Cascade.chain(all);
    }

    private static String value(List<Cascade.El> el, String property) throws java.io.IOException {
        Cascade.Winner winner = Cascade.app().winner(el, property, PHONE);
        return winner == null ? null : winner.value();
    }

    @Test
    @DisplayName("what only Bento draws (the HRV tile, the lines, the check-up command) is hidden in Galassia")
    void onlyBentoIsHiddenElsewhere() throws java.io.IOException {
        String[] tile = { "body", "main.app-shell", "section.condition-card", "div.condition-numbers", "div.tiles",
            "div.tile.tile-small.has-history.only-bento" };
        assertThat(value(in("galassia", tile), "display")).isEqualTo("none");
        assertThat(value(in("bento", tile), "display")).isNotEqualTo("none");
    }

    @Test
    @DisplayName("in Bento the ring stands over the numbers; in Galassia they sit side by side, as before")
    void theRingOverTheNumbers() throws java.io.IOException {
        String[] row = { "body", "main.app-shell", "section.condition-card", "div.readiness" };
        assertThat(value(in("bento", row), "flex-direction")).isEqualTo("column");
        assertThat(value(in("galassia", row), "flex-direction")).isNotEqualTo("column");
    }

    @Test
    @DisplayName("Bento's tabs are four points apart; Galassia's overlap")
    void theTabs() throws java.io.IOException {
        String[] tab = { "body", "main.app-shell", "nav.home-tabs", "a.home-tab" };
        // A tab in the middle of the row: the last one has no margin in either style.
        assertThat(value(Cascade.placed(in("bento", tab), false, false), "margin-right")).isEqualTo("4px");
        assertThat(value(Cascade.placed(in("galassia", tab), false, false), "margin-right")).isEqualTo("-26px");
    }

    @Test
    @DisplayName("in Bento each card carries its own tab, so the open tab slides with its card as in Galassia")
    void eachCardCarriesItsTab() throws java.io.IOException {
        String[] cut = { "body", "main.app-shell.has-carousel[data-home-tab]", "div.home-track", "div.home-slide[data-slide=feed]",
            "div.home-tab-frame", "div.home-tab-cut" };
        assertThat(value(in("bento", cut), "display")).isNotEqualTo("none");
        String[] icon = { "body", "main.app-shell.has-carousel[data-home-tab]", "div.home-track", "div.home-slide[data-slide=feed]",
            "span.home-slide-ico" };
        assertThat(value(in("bento", icon), "display")).isNotEqualTo("none");
    }

    @Test
    @DisplayName("the Bento ring draws itself along its arc, and the seven-day lines and the macro rings draw too")
    void theRingsAndLinesDraw() throws java.io.IOException {
        String[] lit = { "body", "main.app-shell", "section.condition-card", "div.gauge.gauge-hero.is-visible", "canvas.gauge-lit" };
        assertThat(value(in("bento", lit), "animation")).contains("gauge-reveal");
        String[] spark = { "body", "main.app-shell", "section.condition-card", "div.tile", "svg.tile-spark.is-visible" };
        assertThat(value(in("bento", spark), "animation")).contains("spark-reveal");
        String[] arc = { "body", "main.app-shell", "ul.macro-rings.is-visible", "li.macro-ring", "span.macro-ring-dial", "svg",
            "circle.macro-ring-arc" };
        assertThat(value(in("bento", arc), "animation")).contains("macro-ring-draw");
        assertThat(value(in("galassia", arc), "animation")).contains("macro-ring-draw");
        // The calories line draws from the left like the others (21/12, Luca: «Anche questo deve essere animato»).
        String[] burn = { "body", "main.app-shell", "section.condition-card", "div.tile.tile-burn", "svg.burn-line.only-bento.is-visible" };
        assertThat(value(in("bento", burn), "animation")).contains("spark-reveal");
    }

    @Test
    @DisplayName("in Bento the lit ring draws once: the SVG arc under the canvas does not draw along with it")
    void theRingDrawsOnce() throws java.io.IOException {
        String[] arc = { "body", "main.app-shell", "section.condition-card", "div.gauge.gauge-hero.is-lit.is-visible", "svg",
            "g.gauge-ring", "circle.gauge-arc" };
        assertThat(value(in("bento", arc), "animation")).isEqualTo("none");
        assertThat(value(in("galassia", arc), "animation")).contains("gauge-draw");
    }

    @Test
    @DisplayName("the compact Bento home: the condition beside its words, three small tiles over «Bruciate», the day under it")
    void theHomeIsShort() throws java.io.IOException {
        String[] left = { "body", "main.app-shell", "section.condition-card", "div.readiness", "div.readiness-left" };
        assertThat(value(in("bento", left), "display")).isEqualTo("grid");
        String[] tiles = { "body", "main.app-shell", "section.condition-card", "div.condition-numbers", "div.tiles" };
        // Three small tiles out to the card's edges with 24 points between them (15/12 night: «riportale allineate a bordi esterni»).
        assertThat(value(in("bento", tiles), "grid-template-columns"))
                .isEqualTo("minmax(0, 1fr) 24px minmax(0, 1fr) 24px minmax(0, 1fr)");
        String[] burn = { "body", "main.app-shell", "section.condition-card", "div.condition-numbers", "div.tiles",
            "div.tile.tile-burn" };
        String[] today = { "body", "main.app-shell", "section.condition-card", "div.condition-numbers", "div.tiles",
            "div.today-carousel" };
        assertThat(value(in("bento", burn), "order")).isEqualTo("1");
        assertThat(value(in("bento", today), "order")).isEqualTo("2");
        assertThat(value(in("bento", today), "display")).as("in Bento the day sits in the condition card").isEqualTo("none");
        String[] columns = { "body", "main.app-shell", "section.condition-card", "div.condition-numbers", "div.tiles",
            "div.tile.tile-burn", "svg.burn-line.only-bento" };
        assertThat(value(in("galassia", columns), "display")).isEqualTo("none");
    }
}
