package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The schedule exercise rows use the same disclosure language as the weekly-volume card.
 */
class PlanExerciseFoldStyleTest {

    private static final Path BUILDER =
            Path.of("src/main/resources/templates/fragments/plan-builder.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("saved exercises say Expand and Collapse beside the shared chevron")
    void savedExerciseUsesTheVolumeDisclosureMarkup() throws IOException {
        String html = read(BUILDER);

        assertThat(html).containsSubsequence(
                "class=\"plan-exercise-fold-control\"",
                "class=\"card-fold-open\" th:text=\"#{plan.expand}\"",
                "class=\"card-fold-close\" th:text=\"#{plan.collapse}\"",
                "class=\"session-detail-mark\" aria-hidden=\"true\"");
        assertThat(html.split("class=\"plan-exercise-fold-control\"", -1).length - 1)
                .as("new exercises are server-rendered immediately, so there is no second client-side draft row")
                .isEqualTo(1);
        assertThat(html).doesNotContain("plan-exercise-draft-template");
    }

    @Test
    @DisplayName("the exercise disclosure copies the weekly-volume typography and state change")
    void itLooksAndBehavesLikeTheVolumeFold() throws IOException {
        String css = read(CSS);

        int rule = css.indexOf(".plan-exercise-fold-control {");
        String block = css.substring(rule, css.indexOf('}', rule));

        assertThat(block)
                .contains("gap: 8px;")
                .contains("min-height: 44px;")
                .contains("font-family: var(--cond);")
                .contains("font-size: 12.5px;")
                .contains("letter-spacing: 1.4px;")
                .contains("text-transform: uppercase;")
                .contains("color: var(--accent-text);");
        assertThat(css)
                .contains(".plan-builder-exercise .card-fold-close,")
                .contains(".plan-builder-exercise[open] .card-fold-open { display: none; }")
                .contains(".plan-builder-exercise[open] .card-fold-close { display: inline; }")
                .contains(".plan-builder-exercise[open] > .plan-exercise-summary .session-detail-mark")
                .contains("rotate(-135deg)");
    }

    @Test
    @DisplayName("edit actions no longer replace or cover the Collapse control")
    void editActionsLiveInTheOpenBody() throws IOException {
        String html = read(BUILDER);
        String css = read(CSS);

        assertThat(html)
                .contains("<div class=\"plan-exercise-body\">\n            <div class=\"plan-exercise-head-actions\">");
        int actions = css.indexOf(".plan-exercise-head-actions {");
        String block = css.substring(actions, css.indexOf('}', actions));
        assertThat(block)
                .contains("justify-content: flex-end;")
                .doesNotContain("position: absolute")
                .doesNotContain("right:");
        assertThat(css)
                .doesNotContain(".plan-builder-exercise[open] > .plan-exercise-summary .session-detail-mark { display: none; }");
    }
}
