package app.hybrx.model;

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

    /**
     * The labels went with the control.
     *
     * <p>They were {@code appearance.background.*}, one per step, and they named three buttons that
     * are no longer on any screen - which UnusedMessageKeyTest reads as exactly what it is: copy for
     * something nobody can see. They come back written next to the buttons that need them, rather
     * than sitting in both bundles waiting for a picture to be drawn.
     */
    @Test
    @DisplayName("no bundle still carries a label for the control that left")
    void theLabelsWentWithIt() throws IOException {
        assertThat(bundle("/messages.properties")).doesNotContainKey("appearance.background");
        assertThat(bundle("/messages_it.properties")).doesNotContainKey("appearance.background");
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
     * The attribute is still written before the page paints; the control that set it is not.
     *
     * <p><i>"Togli selettore sfondi impostandolo in automatico su spento per ora, poi generero'
     * un'immagine da mettere in sfondo successivamente."</i> So the three buttons left the colour
     * selector and the artwork is off for everybody. What stays is the attribute and everything
     * behind it - the column, the enum, the CHECK, the two rules in the stylesheet - because this is
     * a setting about to be needed again with a different picture behind it.
     *
     * <p>Removed from the markup rather than hidden: a hidden control is still in the document, still
     * reachable by keyboard and still read out by a screen reader.
     */
    @Test
    @DisplayName("the layout writes the attribute, and no longer offers the three steps")
    void theLayoutWritesTheAttributeOnly() throws IOException {
        String layout = Files.readString(LAYOUT, StandardCharsets.UTF_8);

        assertThat(layout)
                .as("the choice is on the element before the page paints, as it always was")
                .contains("data-background=${background}");
        assertThat(layout)
                .as("the control is out while there is no artwork to turn down")
                .doesNotContain("th:each=\"step : ${backgrounds}\"")
                .doesNotContain("name=\"background\"");
    }

    /** An unrecognised value can only become the default; it can never reach the page. */
    @Test
    @DisplayName("anything unexpected falls back to no artwork at all")
    void unknownValuesFallBack() {
        assertThat(Background.fromId("soft")).contains(Background.SOFT);
        assertThat(Background.fromId(" OFF ")).as("trimmed and case-folded").contains(Background.OFF);
        assertThat(Background.fromId("<script>")).isEmpty();
        assertThat(Background.fromIdOrDefault("<script>")).isEqualTo(Background.OFF);
        assertThat(Background.fromIdOrDefault(null)).isEqualTo(Background.OFF);
    }

    /**
     * And every account is answered "off", not only the ones created from now on.
     *
     * <p>The default settles what a new row gets; the accounts that already exist carry whatever they
     * chose, and one of them choosing "full" would be an athlete looking at an artwork nobody else
     * can see and nobody can switch off.
     */
    @Test
    @DisplayName("V67 turns the artwork off for the accounts that already exist")
    void everyAccountIsTurnedOff() throws IOException {
        String migration = Files.readString(
                Path.of("src/main/resources/db/migration/V67__mono_palette_and_background_off.sql"),
                StandardCharsets.UTF_8);

        assertThat(migration).contains("ALTER COLUMN preferred_background SET DEFAULT 'off'");
        assertThat(migration).contains("SET preferred_background = 'off'");
    }

    private static Properties bundle(String resource) throws IOException {
        Properties properties = new Properties();
        try (InputStream stream = BackgroundChoiceTest.class.getResourceAsStream(resource)) {
            properties.load(new InputStreamReader(stream, StandardCharsets.UTF_8));
        }
        return properties;
    }
}
