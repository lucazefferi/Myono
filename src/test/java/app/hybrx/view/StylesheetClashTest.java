package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Two rules with the same single-class selector, meaning two different things.
 *
 * <p>Found the hard way. {@code .tile-warn} was the modifier a dashboard tile takes when the week is
 * spiking — a border and a glow — and, three thousand lines later, the little "estimate" pill inside
 * one of those tiles. Same name, unrelated purposes, and the second one won. So on precisely the
 * weeks the warning existed for, the "this week" tile stopped being a tile: it took
 * {@code display: inline-block}, {@code border-radius: 999px}, 9px type and a pixel of padding,
 * shrank to fit its own label and rendered as a pill. The athlete circled it and asked why the box
 * was round.
 *
 * <p>Nothing in a review catches that. The two rules are nowhere near each other, each reads
 * correctly on its own, and the collision only shows above 150% of a usual week. A whole-file check
 * catches it in a second.
 *
 * <p>Deliberately narrow: single-class selectors only, and only where a later rule silently
 * overrides an earlier one. Grouped selectors, media queries and state variants are all legitimate
 * ways to write the same class twice, and a test that forbade those would be a test people delete.
 */
class StylesheetClashTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    /** A rule whose whole selector is one class: {@code .tile-warn {}. Nothing else counts. */
    private static final Pattern SINGLE_CLASS_RULE =
            Pattern.compile("(?m)^\\.([a-z0-9-]+)\\s*\\{");

    /**
     * The collisions that were already here when this test was written.
     *
     * <p>A ratchet, not an amnesty. Each of these is a later rule adding to or overriding an earlier
     * one for the same element — {@code .app-shell} has its bottom padding re-stated to clear the
     * floating bar — and every one of them is worth reading through one day. None of them is
     * {@code .tile-warn}: none makes an element render as a different kind of thing.
     *
     * <p>They are listed rather than fixed because sweeping sixteen rules across a three-thousand
     * line stylesheet is a change with its own screenshots to take, and it is not the change that
     * was asked for. What matters today is that the next one cannot arrive unnoticed: adding a
     * clashing rule now fails the build, and removing a name from this list is how each one gets
     * retired. {@code menu-soon} was the first to go, with the style itself: the badge for a section
     * listed before it was built, which every section outgrew. {@code hero} went on 26/09: its two
     * paddings (the second replacing the first outright) became none when the hero turned into a
     * card with the home of mock 01 - the card's padding is the only one, and the class itself went
     * with its last rule. {@code job-main} went on 26/09 with the import rows of cut 5, which are the
     * house's rows now. {@code memory-add} went with the notes of cut 7 (26/09), whose box is a sheet now;
     * the name stayed here a day, and left on 27/09. {@code macro-name} went on 28/09, when the macro icons took
     * the colour of the square beside them and its two rules became one.
     */
    private static final Set<String> KNOWN = Set.of(
            "app-shell", "site-footer", "pager", "pager-position",
            "card-top", "thread", "bubble-who", "session-set-plan", "session-set-actual",
            "metric-grid", "metric", "metric-value");

    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("no class is defined twice as a bare single-class rule")
    void noClassIsDefinedTwice() throws IOException {
        String css = withoutComments(Files.readString(CSS, StandardCharsets.UTF_8));

        Set<String> seen = new LinkedHashSet<>();
        List<String> duplicated = new ArrayList<>();
        Matcher rules = SINGLE_CLASS_RULE.matcher(withoutMediaBlocks(flattenGroups(css)));
        while (rules.find()) {
            String name = rules.group(1);
            if (!seen.add(name) && !KNOWN.contains(name)) {
                duplicated.add(name);
            }
        }

        assertThat(duplicated)
                .as("the later rule silently wins; rename one of the two")
                .isEmpty();
    }

    private static String withoutComments(String css) {
        return css.replaceAll("(?s)/\\*.*?\\*/", "");
    }

    /**
     * A grouped selector written over several lines, collapsed onto one.
     *
     * <p>Without this, the last member of a group is read as a rule of its own: in
     *
     * <pre>
     * .gauge-score,
     * .zone-pct { font-variant-numeric: tabular-nums; }
     * </pre>
     *
     * the second line matches "a class flush left followed by a brace" perfectly, and the test reported
     * a collision with {@code .zone-pct}'s real rule elsewhere. That is a false positive against this
     * test's own stated intent — its documentation says grouped selectors are a legitimate way to write
     * the same class twice — and the only reason it had never fired is that no group in the file
     * happened to end on a name used elsewhere.
     */
    private static String flattenGroups(String css) {
        return css.replaceAll(",\\s*\\n\\s*", ", ");
    }

    /**
     * Everything inside a {@code @media} block, dropped.
     *
     * <p>Restating a class at another width is the normal way to write responsive CSS, not a
     * collision. The blocks are indented, so removing every line that is not flush left removes
     * their contents along with them.
     */
    private static String withoutMediaBlocks(String css) {
        return css.replaceAll("(?m)^[ \\t]+.*$", "");
    }

    /**
     * A grouped selector must keep its own declaration block, and here are the two that lost it.
     *
     * <p>Twice now, and both times by the same hand and the same method: removing one selector from
     * a group with a text substitution. A selector list is not a list of independent lines. Deleting
     * the last member takes the declarations of every member with it, and what remains — a few
     * selectors with no body — silently joins the next rule.
     *
     * <p>The first time, the theme panel lost {@code position: absolute} and opened inside the top
     * bar. The second, four disclosure rows inherited {@code display: grid} from the dashboard tiles
     * that happened to follow them, and the readiness word stopped being centred under the ring.
     *
     * <p>Neither failed anything. The stylesheet stayed valid CSS both times — a selector followed
     * by another selector is a group, not an error — so nothing in the build had anything to say,
     * and in a diff it reads as a tidy-up.
     *
     * <p>There is no cheap syntactic check for this: the damaged file is as valid as the healthy
     * one. What can be checked is the outcome, so the two rules that were broken are asserted by
     * what they must declare. It is a ratchet on two known wounds rather than a rule about all
     * grouped selectors, and it is written down as such.
     */
    @Test
    @DisplayName("the rules that lost their block to a grouped-selector edit still have one")
    void groupedSelectorsKeptTheirDeclarations() throws IOException {
        String css = Files.readString(CSS, StandardCharsets.UTF_8);

        // L'ultimo del gruppo, cioè quello che porta il corpo: era .macro-edit > summary, finché la piega
        // degli obiettivi del cibo è diventata un foglio (taglio 6, 26/09) e la sua riga è uscita.
        int pieghe = css.indexOf(".page-top .explain > summary {");
        assertThat(pieghe).as("the 44px disclosure rows still have a rule of their own").isGreaterThan(0);
        String blocco = css.substring(pieghe, css.indexOf('}', pieghe));
        assertThat(blocco)
                .as("a flex row, not the grid the dashboard tiles below it use")
                .contains("display: flex")
                .contains("min-height: 44px")
                .doesNotContain("grid-template-columns");

        int pannello = css.indexOf(".appearance .appearance-panel {");
        assertThat(pannello).as("the theme panel still has a rule of its own").isGreaterThan(0);
        assertThat(css.substring(pannello, css.indexOf('}', pannello)))
                .as("hung under its button rather than laid out inside the bar")
                .contains("position: absolute");
    }
}
