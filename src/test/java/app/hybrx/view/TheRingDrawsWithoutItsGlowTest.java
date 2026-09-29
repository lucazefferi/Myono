package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The arc that draws itself carries no blur; the glow lives on a layer of its own.
 *
 * <p>Same report as {@link NothingBlursWhatIsBehindItTest}, the other half of it: the first seconds
 * of the home stuttered on the phone. The ring draws itself by animating {@code stroke-dashoffset}
 * for two and a half seconds, and in Blink a dash that changes re-lays out the SVG and repaints all
 * of it, every frame. With the arc's two {@code drop-shadow} filters that was two blurs per frame on
 * a 156-point drawing at scale 3 — measured at about 90 repaints a second for the length of the
 * draw (docs/DECISIONI.md, 29/09).
 *
 * <p>So the filters moved to {@code .gauge-glow-arc}, a circle in a second {@code <svg>} that only
 * fades in and beats — opacity and scale, the two things a browser animates without repainting —
 * and the arc keeps its animation, and nothing else. What this pins is the split, because the day
 * somebody puts the filter back on the arc for the glow to "follow the head" nothing goes visibly
 * wrong on a desktop.
 */
class TheRingDrawsWithoutItsGlowTest {

    private static final Path HERO =
            Path.of("src/main/resources/templates/fragments/readiness-hero.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    @Test
    @DisplayName("the animated arc has no filter, and the glow is a circle in its own svg")
    void theGlowIsNotOnTheArc() throws IOException {
        String css = withoutComments(Files.readString(CSS, StandardCharsets.UTF_8));

        assertThat(rule(css, ".gauge-arc"))
                .as("the arc animates stroke-dashoffset: a filter here is recomputed on every frame of the draw")
                .doesNotContain("filter");
        assertThat(rule(css, ".gauge-glow-arc"))
                .as("the glow is the arc's old drop-shadow, on the circle that never redraws")
                .contains("drop-shadow(0 0 12px")
                .contains("drop-shadow(0 0 30px");
        assertThat(rule(css, ".gauge-glow"))
                .as("a layer of its own from the first frame, or it is painted with the rest")
                .contains("will-change: opacity");

        // Only opacity and scale move on the glow: a transform would undo the -90 rotation the
        // ring's svgs share, and a filter would be the expensive version back again.
        String glowIn = keyframes(css, "gauge-glow-in");
        String glowBeat = keyframes(css, "gauge-glow-beat");
        assertThat(glowIn).contains("opacity").doesNotContain("filter").doesNotContain("transform");
        assertThat(glowBeat).contains("scale").doesNotContain("filter").doesNotContain("transform");
        assertThat(css)
                .as("it lights up over the same time and curve as the arc draws")
                .contains("gauge-glow-in 2.5s cubic-bezier(.2, .75, .3, 1)");
    }

    @Test
    @DisplayName("the glow traces the arc the server drew, on its own svg, under the number")
    void theGlowTracesTheArc() throws IOException {
        String hero = Files.readString(HERO, StandardCharsets.UTF_8);
        int glow = hero.indexOf("<svg class=\"gauge-glow\"");
        assertThat(glow).as("a second svg for the glow").isGreaterThan(0);
        assertThat(glow)
                .as("after the ring's svg, so its own repaint never touches the ring")
                .isGreaterThan(hero.indexOf("</svg>"));
        assertThat(glow)
                .as("before the reading, which stays crisp on top of it")
                .isLessThan(hero.indexOf("<div class=\"gauge-inner\">"));
        assertThat(hero.substring(glow, hero.indexOf("</svg>", glow)))
                .as("same circle, same server-written offset as the arc")
                .contains("class=\"gauge-glow-arc\" cx=\"70\" cy=\"70\" r=\"62\"")
                .contains("stroke-dashoffset=${summary.readinessDashOffset(389.6)}");
    }

    /** The declarations of the first rule whose selector list is exactly this one. */
    private static String rule(String css, String selector) {
        int at = css.indexOf("\n" + selector + " {");
        assertThat(at).as("a rule for " + selector).isGreaterThan(0);
        return css.substring(at, css.indexOf("}", at));
    }

    private static String keyframes(String css, String name) {
        int at = css.indexOf("@keyframes " + name + " ");
        assertThat(at).as("keyframes " + name).isGreaterThan(0);
        int end = css.indexOf("\n}", at);
        return css.substring(at, end < 0 ? css.indexOf("}", at) : end);
    }

    private static String withoutComments(String css) {
        return css.replaceAll("(?s)/\\*.*?\\*/", "");
    }
}
