package app.koraei.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The background artwork is the athlete's decision, in three steps.
 *
 * <p>The artwork is deliberately faint, and faint is a judgement made on one screen. On a bright phone
 * outdoors it can read as smudges, and somebody who finds texture behind text tiring should be able to
 * turn it off rather than put up with it — so it is a control in the top bar beside the colours, not a
 * setting buried in the profile.
 *
 * <p>Four places have to agree about the same three ids and none of them is Java: the message bundles
 * hold the labels, the stylesheet dims the artwork by {@code data-background}, V39 holds a CHECK
 * constraint, and the layout writes the attribute. A fourth step added to the enum and nowhere else
 * compiles perfectly and ships a button labelled {@code ??appearance.background.dim_it??} that changes
 * nothing and is refused on save.
 */
class BackgroundChoiceTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path LAYOUT = Path.of("src/main/resources/templates/layout.html");
    private static final Path MIGRATION =
            Path.of("src/main/resources/db/migration/V39__background_intensity.sql");

    @ParameterizedTest
    @DisplayName("every step has an English and an Italian label")
    @EnumSource(Background.class)
    void hasLabels(Background step) throws IOException {
        assertThat(bundle("/messages.properties"))
                .containsKey("appearance.background." + step.messageSuffix());
        assertThat(bundle("/messages_it.properties"))
                .containsKey("appearance.background." + step.messageSuffix());
    }

    @ParameterizedTest
    @DisplayName("every step is allowed by the CHECK constraint")
    @EnumSource(Background.class)
    void isStorable(Background step) throws IOException {
        assertThat(Files.readString(MIGRATION, StandardCharsets.UTF_8))
                .as("V39 would refuse to store %s", step)
                .contains("'" + step.id() + "'");
    }

    /**
     * Only the two steps that change anything are in the stylesheet.
     *
     * <p>"full" is the artwork as drawn, so it has no rule — a rule restating the default is a rule that
     * drifts from it. The other two do: "soft" halves it, "off" removes the element rather than making it
     * transparent, because there is nothing to composite and no reason to keep painting it.
     */
    @Test
    @DisplayName("soft dims the artwork, off removes it, full needs no rule at all")
    void theStylesheetHonoursTheChoice() throws IOException {
        String css = Files.readString(CSS, StandardCharsets.UTF_8);

        assertThat(css).contains(":root[data-background=\"soft\"] body::after { opacity: .4; }");
        assertThat(css).contains(":root[data-background=\"off\"] body::after { display: none; }");
        assertThat(css)
                .as("the light theme is dimmed from its own starting point")
                .contains(":root[data-theme=\"light\"][data-background=\"soft\"] body::after");
        assertThat(css)
                .as("full is the default: a rule for it would be a second place to change it")
                .doesNotContain("[data-background=\"full\"]");
    }

    /**
     * The choice is on the element before the page paints, and it works without JavaScript.
     *
     * <p>Same reasoning as the theme: an attribute applied by script after paint means the athlete sees
     * the artwork they turned off, flash, and then the page they asked for. And the control is a submit
     * button in the form that is already there, so it works with scripts blocked.
     */
    @Test
    @DisplayName("the layout writes the attribute and offers the three steps as buttons")
    void theLayoutRendersTheControl() throws IOException {
        String layout = Files.readString(LAYOUT, StandardCharsets.UTF_8);

        assertThat(layout).contains("data-background=${background}");
        assertThat(layout)
                .contains("th:each=\"step : ${backgrounds}\"")
                .contains("name=\"background\"")
                .as("the current step is marked for a screen reader too, not by colour alone")
                .contains("aria-current=${step.id() == background} ? 'true' : null");
    }

    /** An unrecognised value can only become the default; it can never reach the page. */
    @Test
    @DisplayName("anything unexpected falls back to the artwork as drawn")
    void unknownValuesFallBack() {
        assertThat(Background.fromId("soft")).contains(Background.SOFT);
        assertThat(Background.fromId(" OFF ")).as("trimmed and case-folded").contains(Background.OFF);
        assertThat(Background.fromId("<script>")).isEmpty();
        assertThat(Background.fromIdOrDefault("<script>")).isEqualTo(Background.FULL);
        assertThat(Background.fromIdOrDefault(null)).isEqualTo(Background.FULL);
    }

    private static Properties bundle(String resource) throws IOException {
        Properties properties = new Properties();
        try (InputStream stream = BackgroundChoiceTest.class.getResourceAsStream(resource)) {
            properties.load(new InputStreamReader(stream, StandardCharsets.UTF_8));
        }
        return properties;
    }
}
