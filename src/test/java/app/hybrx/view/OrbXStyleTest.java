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
 * <p>Its visual reference is the secondary "Save the exercise" button: dark metal face, thin border
 * and the same raised edge. The X itself is centered in the 44px target. There is deliberately no
 * glow, sheen animation, rotation or destructive red variant.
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
    @DisplayName("X controls use the same metal, border and lift as Save the exercise")
    void xMatchesTheSecondarySaveButtonMaterial() throws IOException {
        String css = read(APP);
        int start = css.indexOf("button.orb-x,");
        String rule = css.substring(start, css.indexOf('}', start));

        assertThat(rule)
                .contains("--solid: var(--surface-2);")
                .contains("width: 44px;")
                .contains("height: 44px;")
                .contains("border: 1px solid var(--line);")
                .contains("background: var(--metal-face);")
                .contains("var(--edge-lit)")
                .contains("var(--lift-edge)")
                .contains("var(--shadow-card)");
    }

    @Test
    @DisplayName("the X stays centered and carries no glow or animation")
    void xHasNoGlowOrAnimation() throws IOException {
        String css = read(APP);

        assertThat(css)
                .contains(".orb-x-mark {")
                .contains("transform: none;")
                .doesNotContain(".orb-x::before")
                .doesNotContain(".orb-x::after")
                .doesNotContain("rotate(90deg)")
                .doesNotContain("--orb-x-color")
                .doesNotContain("button.delete-x {");
    }
}
