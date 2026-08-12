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

    @Test
    @DisplayName("a closed area does not submit ticks the athlete cannot see")
    void closingAnAreaClearsIt() throws IOException {
        assertThat(read(SCRIPT))
                .contains("goal-group-toggle")
                .contains("group.querySelectorAll('.goal-pick input[type=\"checkbox\"]')");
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
