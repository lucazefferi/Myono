package app.koraei.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The delete button on a workout in the history sits in the card's own top-right corner.
 *
 * <p>Reported from a live screen. It was laid out as a column beside the card, and on a phone the row
 * wrapped: the × came to rest on its own line, a lone circle under one workout and above the next,
 * belonging to neither. Every athlete who pressed it was guessing which one it would delete.
 *
 * <p>Absolutely positioned rather than moved inside the card, because the card is a link and a form
 * inside an anchor is not valid markup. That leaves three things that have to stay true together, and
 * they are what this pins: the button is scoped to the history so the schedule library beside it is
 * untouched, the card leaves room on its right so a long title never runs under the ×, and the box is
 * given an explicit size — shrink-to-fit produced a form as wide as the whole card, which put the
 * button over the title while every source-level rule about it was satisfied.
 */
class HistoryDeleteTest {

    private static final Path FRAGMENT =
            Path.of("src/main/resources/templates/fragments/workout-history.html");
    private static final Path STYLESHEET = Path.of("src/main/resources/static/css/app.css");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /** The row is marked, so the corner treatment belongs to the history and to nothing else. */
    @Test
    @DisplayName("only the history rows are positioned, not every card in the application")
    void theRuleIsScopedToTheHistory() throws IOException {
        assertThat(read(FRAGMENT))
                .as("plan-card-row is shared with the schedule library, which keeps its own layout")
                .contains("class=\"plan-card-row history-row\"");
        assertThat(read(STYLESHEET))
                .contains(".history-row { position: relative; }")
                .contains(".history-row .history-delete {");
    }

    /**
     * The corner, and the room the title needs to stay out of it.
     *
     * <p>Two halves of one decision: a button in the corner with no padding beside it is a button
     * with a schedule name printed underneath it.
     */
    @Test
    @DisplayName("the button is in the top right and the title is kept clear of it")
    void theButtonSitsInTheCorner() throws IOException {
        String css = read(STYLESHEET);

        assertThat(css).contains("position: absolute;\n  top: 2px;\n  right: 2px;");
        assertThat(css)
                .as("room on the card's right, or a long name runs under the button")
                .contains(".history-row .plan-card-link { padding-right: 48px; }");
    }

    /**
     * The size is stated rather than left to shrink-to-fit.
     *
     * <p>This is the one that cost a round of debugging: absolutely positioned, the form should hug
     * its 44px button, and it came out as wide as the card — so the × was drawn over the title while
     * "position: absolute; right: 2px" was true and looked correct in review. Two numbers cannot be
     * argued with.
     */
    @Test
    @DisplayName("the button's box is 44px by 44px, said out loud")
    void theBoxIsGivenASize() throws IOException {
        String css = read(STYLESHEET);
        int start = css.indexOf(".history-row .history-delete {");
        String rule = css.substring(start, css.indexOf('}', start));

        assertThat(rule).contains("width: 44px").contains("height: 44px");
    }

    /**
     * Quiet in the corner, and still a full tap target.
     *
     * <p>A bordered circle in every card corner competes with the workout for attention, and the
     * workout is what the page is for. The border and the fill come back under a finger or a
     * keyboard focus, so nothing is hidden from anybody who is reaching for it — and the 44px box
     * stays 44px, which is the rule this application holds every tap target to.
     */
    @Test
    @DisplayName("the circle appears on hover and focus, and the target never shrinks")
    void itIsQuietWithoutBeingSmall() throws IOException {
        String css = read(STYLESHEET);

        assertThat(css)
                .contains(".history-row .history-delete .rbtn { border-color: transparent;"
                        + " background: transparent; }");
        assertThat(css)
                .as("focus-visible as well as hover: a keyboard has no pointer to reveal it")
                .contains(".history-row .history-delete .rbtn:focus-visible {");
        assertThat(css)
                .as("nothing shrinks the button: 44px is the floor for anything meant to be tapped")
                .doesNotContain(".history-row .history-delete .rbtn { width:");
    }
}
