package app.hybrx.view;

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
 * The precedence trap that broke the week strip, forbidden from coming back.
 *
 * <p>Seen in production: the barbell and the shoes rendered, but so did the discipline name, one
 * letter to a line down a forty-pixel column — "C / o / r / s / a". The cause is a Thymeleaf
 * ordering rule. {@code th:replace} has precedence 100 and {@code th:case} 400, so put on the same
 * tag the replace fires first and inserts the icon unconditionally, for every branch of the switch,
 * and the default branch's name draws too. The fix nests the replace inside the {@code th:case}
 * element, so the case decides first and only the matching branch's replace runs.
 *
 * <p>Rendering the fragment to prove it needs the Spring expression engine and a full context; this
 * reads the template instead and forbids the one shape that is always wrong — {@code th:case} and
 * {@code th:replace}/{@code th:insert} on the same tag — which is cheap, needs no engine, and is
 * exactly the mistake that shipped.
 */
class WeekStripIconRenderTest {

    private static final Path STRIP =
            Path.of("src/main/resources/templates/fragments/week-strip.html");

    /** A single opening tag, captured so its attributes can be inspected together. */
    private static final Pattern TAG = Pattern.compile("<[a-zA-Z][^>]*>", Pattern.DOTALL);

    @Test
    @DisplayName("no tag carries both th:case and th:replace/th:insert")
    void theSwitchDoesNotReplaceOnTheCaseElement() throws IOException {
        String html = Files.readString(STRIP, StandardCharsets.UTF_8);

        Matcher tag = TAG.matcher(html);
        while (tag.find()) {
            String opening = tag.group();
            boolean hasCase = opening.contains("th:case");
            boolean hasInclude = opening.contains("th:replace") || opening.contains("th:insert");
            assertThat(hasCase && hasInclude)
                    .as("th:replace runs before th:case on the same tag, so the icon would render "
                            + "for every branch; nest the replace inside the case element instead:\n%s",
                            opening)
                    .isFalse();
        }
    }

    /** And the switch is still there — the icons are chosen by discipline, not printed as names. */
    @Test
    @DisplayName("the discipline is drawn by a th:switch over its name")
    void theDisciplineIsAnIconSwitch() throws IOException {
        String html = Files.readString(STRIP, StandardCharsets.UTF_8);
        assertThat(html).contains("class=\"week-sport-icon\" th:switch=\"${sport.name()}\"");
        assertThat(html).contains("icon('sport-running')")
                .contains("icon('sport-walking')")
                .contains("icon('sport-strength')");
    }
}
