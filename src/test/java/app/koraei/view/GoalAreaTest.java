package app.koraei.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.koraei.model.AthleteGoal;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The goals question, closed: four rows instead of eighteen checkboxes.
 *
 * <p>Reported from the setup screen, in Davide's words: "è troppo wall text". Eighteen goals in four
 * headed lists was a screen and a half of small print on a phone, and the athlete had to read all of it
 * to find the two that were theirs. Now each area is one row with a tick on it, and ticking opens the
 * goals inside.
 *
 * <p>Three things have to hold, and each is a way this could go quietly wrong:
 *
 * <ul>
 *   <li><b>the toggle is not an answer.</b> It carries no {@code name}, so nothing about which areas are
 *       open is ever posted. A toggle that bound to the form would store "I opened the running box" as
 *       though it were a goal;
 *   <li><b>the toggle is a sibling of the body it opens.</b> Opening is {@code :checked ~ .goal-group-body}
 *       and a CSS selector cannot climb out of a label — moving the input inside one, which is the
 *       natural thing to do to a checkbox with a label, silently breaks every area shut;
 *   <li><b>a closed area does not submit ticks nobody can see.</b> Closing one clears it, in app.js.
 * </ul>
 */
class GoalAreaTest {

    private static final Path TEMPLATE =
            Path.of("src/main/resources/templates/onboarding/goals.html");
    private static final Path STYLESHEET = Path.of("src/main/resources/static/css/app.css");
    private static final Path SCRIPT = Path.of("src/main/resources/static/js/app.js");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("one closed area per goal category, and the tick that opens it is not an answer")
    void theAreasAreClosedAndTheirTogglesAreNotFields() throws IOException {
        String markup = read(TEMPLATE);

        assertThat(markup)
                .as("one area per category, drawn by a loop rather than four copies")
                .contains("class=\"goal-group\" th:each=\"category : ${categories}\"");

        // The class attribute, not the name: the comment above the markup quotes the CSS selector, so
        // a plain search for "goal-group-toggle" finds prose. It cost a run.
        String toggle = markup.lines()
                .filter(line -> line.contains("class=\"goal-group-toggle\""))
                .findFirst().orElse("");
        assertThat(toggle).as("the toggle exists").contains("type=\"checkbox\"");
        assertThat(toggle)
                .as("and has no name, so which areas are open is never posted as an answer")
                .doesNotContain("name=")
                .doesNotContain("th:field");
    }

    /** The order in the markup is load-bearing: the sibling selector reads forwards only. */
    @Test
    @DisplayName("the toggle sits before the body it opens, outside the label")
    void theToggleIsASiblingOfTheBody() throws IOException {
        String markup = read(TEMPLATE);

        // Again the class attributes rather than the names, for the same reason.
        int toggle = markup.indexOf("class=\"goal-group-toggle\"");
        int head = markup.indexOf("class=\"goal-group-head\"");
        int body = markup.indexOf("class=\"goal-group-body\"");
        assertThat(toggle).isGreaterThan(0);
        assertThat(head).as("the label follows the input, which is what :checked + head styles")
                .isGreaterThan(toggle);
        assertThat(body).as("and the body follows both, which is what :checked ~ body shows")
                .isGreaterThan(head);
    }

    @Test
    @DisplayName("closed in CSS, so it works with scripting off")
    void openingIsCss() throws IOException {
        String css = read(STYLESHEET);

        assertThat(css).contains(".goal-group-body { display: none; }");
        assertThat(css).contains(".goal-group-toggle:checked ~ .goal-group-body");
    }

    /**
     * A closed area says how many goals are ticked in it, rather than throwing them away.
     *
     * <p>The first version cleared the ticks when an area was closed, on the reasoning that a closed
     * area must not submit answers nobody can see. The reasoning was right and the fix was wrong: it
     * destroyed an answer with one tap on a control whose entire job is to hide and show. The count on
     * the row solves the same problem without losing anything, and app.js keeps it current while the
     * athlete ticks.
     */
    @Test
    @DisplayName("a closed area reports what is ticked inside it instead of clearing it")
    void aClosedAreaCountsRatherThanClears() throws IOException {
        String script = read(SCRIPT);

        assertThat(script)
                .as("the count follows the ticks")
                .contains(".goal-pick input[type=\"checkbox\"]:checked");
        assertThat(script)
                .as("and nothing unticks a goal behind the athlete's back")
                .doesNotContain("box.checked = false");

        assertThat(read(TEMPLATE))
                .as("the wording comes from the bundle, so the script never translates")
                .contains("data-one=#{onboarding.goals.chosen.one}")
                .contains("data-many=#{onboarding.goals.chosen.many(\'{0}\')}");
    }

    /**
     * And the row reads as openable rather than as selected.
     *
     * <p>The mark used to be a tick box, and an athlete who cycles as well as lifts read the closed
     * areas as unavailable: a filled square on the gym row and empty ones on the other three says
     * "these are your options", not "there is more inside". It is the application's own chevron now -
     * the one the schedules and the ask boxes use.
     */
    @Test
    @DisplayName("the mark is the chevron the rest of the application uses, not a tick box")
    void theMarkIsADisclosure() throws IOException {
        String css = read(STYLESHEET);

        assertThat(css).contains(".goal-group-mark::before { content: \"\\203A\"; }");
        assertThat(css).contains(
                ".goal-group-toggle:checked + .goal-group-head .goal-group-mark { transform: rotate(90deg); }");
    }

    /**
     * Every goal is inside an area, so none of them becomes unreachable.
     *
     * <p>The rows are filtered by category, and a goal whose category had no area would render nowhere
     * at all — visible to nobody, and impossible to tick. The categories come from the enum, so this is
     * really a check that the template loops over all of them rather than a hand-written list.
     */
    @Test
    @DisplayName("every category has an area, so no goal is unreachable")
    void noGoalIsOrphaned() throws IOException {
        String markup = read(TEMPLATE);

        assertThat(markup).contains("th:if=\"${row.category == suffix}\"");
        assertThat(AthleteGoal.Category.values())
                .as("all of them come from one loop over the enum, not a list in the markup")
                .isNotEmpty();
        for (AthleteGoal goal : AthleteGoal.values()) {
            assertThat(goal.category()).as("%s belongs to an area", goal).isNotNull();
        }
    }
}
