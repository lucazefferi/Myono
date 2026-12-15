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
}
