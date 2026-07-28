package app.koraei.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The bottom bar must not be able to go lopsided or inert again.
 *
 * <p>Two defects lived in the same decision — a microphone {@code <button>} hidden until script
 * confirmed the browser could transcribe. The bar was five fixed grid columns wide, and a
 * {@code display:none} grid item vacates its column instead of collapsing it, so on every page
 * without a chat field the four icons packed to the left and left an empty column on the right.
 * And where the button did appear without a chat field to dictate into, the script returned early,
 * so it was there and did nothing at all when tapped.
 *
 * <p>Both fixes are properties of two files rather than of any Java class, which is why this test
 * reads them. A future change that hides the control again, drops its {@code href}, or pins the bar
 * back to a fixed number of columns brings one of the two defects back with it, and nothing else in
 * the suite would notice.
 */
class BottomBarTest {

    private static final Path LAYOUT = Path.of("src/main/resources/templates/layout.html");
    private static final Path STYLES = Path.of("src/main/resources/static/css/app.css");

    /** The microphone element, from its id to the end of its opening tag. */
    private static final Pattern MIC_TAG =
            Pattern.compile("<(\\w+)([^>]*\\bid=\"mic-button\"[^>]*)>", Pattern.DOTALL);

    /** The declarations inside {@code .bottom-bar { ... }}. */
    private static final Pattern BAR_RULE =
            Pattern.compile("\\.bottom-bar\\s*\\{([^}]*)}", Pattern.DOTALL);

    @Test
    @DisplayName("the microphone leads somewhere even with no JavaScript, and is never hidden")
    void theMicrophoneIsAlwaysUsable() throws IOException {
        Matcher mic = MIC_TAG.matcher(Files.readString(LAYOUT, StandardCharsets.UTF_8));
        assertThat(mic.find()).as("no element with id=\"mic-button\" in the layout").isTrue();

        String tag = mic.group(1);
        String attributes = mic.group(2);

        // A link, so the control works before app.js runs and on browsers that never upgrade it.
        assertThat(tag).as("the microphone must be an anchor, not a button").isEqualTo("a");
        assertThat(attributes)
                .as("it needs an href: without one it is a control that does nothing")
                .containsPattern("th:href=|href=");
        // "hidden" here would take the middle slot out of the bar and unbalance the icons.
        assertThat(attributes)
                .as("the microphone must not start hidden")
                .doesNotContainPattern("(?<![-\\w])hidden(?![-\\w])");
    }

    @Test
    @DisplayName("the bar's layout does not depend on how many children it has")
    void theBarCannotGoLopsided() throws IOException {
        Matcher rule = BAR_RULE.matcher(Files.readString(STYLES, StandardCharsets.UTF_8));
        assertThat(rule.find()).as("no .bottom-bar rule in the stylesheet").isTrue();

        String declarations = rule.group(1);
        assertThat(declarations)
                .as("flex spaces out whatever children are actually present")
                .contains("display: flex");
        assertThat(declarations)
                .as("named columns leave a hole behind any child that is not rendered")
                .doesNotContain("grid-template-columns");
    }
}
