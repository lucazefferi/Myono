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
 * <p>The important part is not only that they look alike. Some live in the top-right corner of a
 * card, so animating the whole 44px circle would make the light or the focus treatment cross the
 * card edge. The orb itself stays fixed; only the clipped sheen and the glyph move.
 */
class OrbXStyleTest {

    private static final Path APP = Path.of("src/main/resources/static/css/app.css");
    private static final Path CHECKIN = Path.of("src/main/resources/static/css/checkin.css");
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

    /** Close and delete crosses use the same orb; danger remains a colour distinction. */
    @Test
    @DisplayName("every application X control uses the shared orb and animated mark")
    void everyCrossUsesTheOrb() throws IOException {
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

    /** The animation is allowed to move inside the circle, never the circle itself. */
    @Test
    @DisplayName("the luminous animation is clipped inside a stationary 44px circle")
    void animationStaysInsideTheCircle() throws IOException {
        String css = read(APP);
        int start = css.indexOf("button.orb-x,");
        String rule = css.substring(start, css.indexOf('}', start));

        assertThat(rule)
                .contains("width: 44px;")
                .contains("height: 44px;")
                .contains("overflow: hidden;");
        assertThat(css)
                .contains(".orb-x:hover::after,")
                .contains(".orb-x:focus-visible::after {")
                .contains(".orb-x:hover .orb-x-mark,")
                .contains("rotate(90deg)")
                .as("the outer orb must not grow into a containing card")
                .doesNotContain(".orb-x:hover { transform:");
    }

    /** Card-adjacent orbs keep enough static inset for the small halo and keyboard outline. */
    @Test
    @DisplayName("card-edge X controls reserve clearance around the orb")
    void cardEdgesHaveClearance() throws IOException {
        String css = read(APP);

        assertThat(css)
                .contains("top: 8px;\n  right: 8px;")
                .contains(".history-row .plan-card-link { padding-right: 60px; }")
                .contains(".plan-exercise-head-actions {")
                .contains("right: 13px;");
        assertThat(read(CHECKIN))
                .contains(".checkin-close {")
                .contains("flex: 0 0 44px;")
                .contains("margin: 0;");
    }

    /** Motion-sensitive users get neither the sweep nor the quarter-turn. */
    @Test
    @DisplayName("reduced motion keeps the X still and suppresses the sheen sweep")
    void reducedMotionStopsTheAnimation() throws IOException {
        String css = read(APP);

        assertThat(css)
                .contains("@media (prefers-reduced-motion: reduce) {")
                .contains(".orb-x::after,")
                .contains(".orb-x-mark {")
                .contains("opacity: 0;")
                .contains("transform: translateY(-1px);");
    }
}
