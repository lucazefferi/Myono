package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Every literal X control is one component.
 *
 * <p>The visible control is deliberately just the X. The 44px box remains as an invisible touch
 * target, but it has no face, border, shadow, glow, circle or animation.
 */
class OrbXStyleTest {

    private static final Path APP = Path.of("src/main/resources/static/css/app.css");
    private static final Path LAYOUT = Path.of("src/main/resources/templates/layout.html");
    private static final Path PLAN =
            Path.of("src/main/resources/templates/fragments/plan-builder.html");
    private static final Path HISTORY =
            Path.of("src/main/resources/templates/fragments/workout-history.html");
    private static final Path NUTRITION =
            Path.of("src/main/resources/templates/fragments/nutrition-card.html");
    private static final Path DAILY =
            Path.of("src/main/resources/templates/fragments/daily-check-in.html");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("every application X control uses the shared X component")
    void everyCrossUsesTheSharedComponent() throws IOException {
        assertThat(read(LAYOUT))
                .contains("class=\"rbtn menu-close orb-x\"")
                .contains("class=\"orb-x-mark\" aria-hidden=\"true\">×</span>");
        assertThat(read(PLAN))
                .contains("class=\"plan-exercise-remove delete-x orb-x\"")
                .contains("class=\"rbtn delete-x orb-x\"");
        assertThat(read(HISTORY)).contains("class=\"rbtn delete-x orb-x\"");
        assertThat(read(NUTRITION)).contains("class=\"rbtn delete-x orb-x\"");
        assertThat(read(DAILY)).contains("class=\"checkin-close orb-x\"");
    }

    @Test
    @DisplayName("X controls keep a 44px target but draw no button surface")
    void xIsOnlyAVisibleGlyph() throws IOException {
        String css = read(APP);
        int start = css.indexOf("button.orb-x,");
        String rule = css.substring(start, css.indexOf('}', start));

        assertThat(rule)
                .contains("width: 44px;")
                .contains("height: 44px;")
                .contains("border: 0;")
                .contains("border-radius: 0;")
                .contains("background: transparent;")
                .contains("box-shadow: none;")
                .doesNotContain("var(--metal-face)")
                .doesNotContain("var(--lift-edge)")
                .doesNotContain("var(--shadow-card)");
    }

    @Test
    @DisplayName("the X has no glow, rotation or pressed button face")
    void xHasNoEffects() throws IOException {
        String css = read(APP);

        assertThat(css)
                .contains(".orb-x-mark {")
                .contains("transform: none;")
                .contains("button.orb-x:active {")
                .contains("background: transparent;")
                .contains("box-shadow: none;")
                .doesNotContain(".orb-x::before")
                .doesNotContain(".orb-x::after")
                .doesNotContain("rotate(90deg)")
                .doesNotContain("--orb-x-color")
                .doesNotContain("button.delete-x {");
    }
}
