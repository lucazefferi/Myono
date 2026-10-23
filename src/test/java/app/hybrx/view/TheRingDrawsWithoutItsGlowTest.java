package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The ring has no glow around it (Luca, 23/10: <i>«togli effetto flow»</i>, and by «flow» he meant <i>the luminous halo around the
 * ring</i>).
 *
 * <p>It had three: a soft halo behind the whole circle ({@code .gauge::before}), the arc's own glow in a second {@code <svg>}
 * ({@code .gauge-glow}, which lit up as the arc drew and beat with it) and a heartbeat that pulsed a second glowing arc for as long as
 * the page stayed open ({@code .gauge-pulse}). All three are gone, with their keyframes. What stays is the arc drawing itself and the
 * spark that goes off when it arrives.
 *
 * <p>This pins the absence: the day somebody puts a glow back "to make the ring pop" it is a decision, not a drift. And the arc keeps
 * carrying no filter of its own - in Blink a dash that changes repaints the whole SVG each frame, filters included.
 */
class TheRingDrawsWithoutItsGlowTest {

    private static final Path HERO =
            Path.of("src/main/resources/templates/fragments/readiness-hero.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    @Test
    @DisplayName("the ring has no halo, no glowing arc and no heartbeat of light")
    void thereIsNoGlowAroundTheRing() throws IOException {
        String css = Files.readString(CSS, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
        String hero = Files.readString(HERO, StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", "");

        assertThat(css)
                .doesNotContain(".gauge::before")
                .doesNotContain(".gauge-glow")
                .doesNotContain("gauge-glow-in")
                .doesNotContain("gauge-glow-beat")
                .doesNotContain(".gauge-pulse")
                .doesNotContain("gauge-heartbeat");
        assertThat(hero)
                .doesNotContain("gauge-glow")
                .doesNotContain("gauge-pulse");
    }

    @Test
    @DisplayName("the arc that draws itself carries no filter")
    void theArcHasNoFilter() throws IOException {
        String css = Files.readString(CSS, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
        int at = css.indexOf("\n.gauge-arc {");
        assertThat(at).as(".gauge-arc is a rule of its own").isGreaterThan(0);
        assertThat(css.substring(at, css.indexOf('}', at)))
                .as("a filter here is recomputed on every frame of the draw")
                .doesNotContain("filter");
    }
}
