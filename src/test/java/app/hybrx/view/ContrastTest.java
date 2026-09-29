package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import app.hybrx.model.Accent;
import app.hybrx.model.Theme;

/**
 * Every colour this application writes text in, measured against the surface it is written on.
 *
 * <p>The stylesheet already carries these numbers in its comments — "measured 8.8 : 1", "--mut2 was
 * 3.2 : 1, which is under the 4.5 : 1 that body text needs". Those comments exist because the greys
 * shipped too quiet once and had to be lifted after somebody read the dashboard outdoors. A comment
 * records a measurement that was taken; this takes it again on every build, in both themes, and fails
 * when a colour drifts under the line.
 *
 * <p>WCAG 2.1 AA: 4.5 : 1 for body text, 3 : 1 for large text. Everything here is held to 4.5,
 * because the greys checked here carry the small print — the units, the hints, the tile captions —
 * and that is precisely the text a lower bar would excuse.
 *
 * <p>Only opaque colours. A token written {@code rgba(255,255,255,.09)} has no contrast of its own
 * until it is composited, and guessing what it lands on would produce a number that is not the one on
 * screen. Those are borders and fills rather than text, so nothing that carries a letter is skipped.
 * The one computed form supported is {@code color-mix(in srgb, var(--accent) N%, black|white)}, which
 * is how the accent's text variant is derived and is straightforward to resolve exactly.
 */
class ContrastTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    /** The floor for body text, from WCAG 2.1 AA. */
    private static final double AA = 4.5;

    /**
     * A palette as the browser resolves it: the dark base, the light block over it when the palette is a light one, and the
     * palette's own rule over both.
     *
     * <p>Since 29/09 there are four palettes and each carries its ground (two dark, two light), so the measures are per palette and
     * in the theme the palette is drawn on - a link in Blueberry on a dark page is not a case that exists. Read from the
     * stylesheet, not copied here: a copy is a second definition of the palette and would pass while the application shipped
     * something else (it did, once, with a pink retuned in the stylesheet and not here).
     */
    private static Map<String, String> palette(Accent accent) throws IOException {
        Map<String, String> tokens = new LinkedHashMap<>(tokens(":root {"));
        if (accent.theme() == Theme.LIGHT) {
            tokens.putAll(tokens(":root[data-theme=\"light\"] {"));
        }
        if (accent != Accent.DEFAULT) {
            tokens.putAll(tokens(":root[data-accent=\"" + accent.id() + "\"],"));
        }
        return tokens;
    }

    @Test
    @DisplayName("dark theme: every text colour clears 4.5 : 1 on the page and on a card")
    void darkThemeIsLegible() throws IOException {
        assertTextIsLegible(tokens(":root {"), "dark");
    }

    @Test
    @DisplayName("light theme: every text colour clears 4.5 : 1 on the page and on a card")
    void lightThemeIsLegible() throws IOException {
        assertTextIsLegible(tokens(":root[data-theme=\"light\"] {"), "light");
    }

    /**
     * The ink written on a filled accent button, on that palette's fill.
     *
     * <p>Not one value for all any more: dark on the orange and the lime, light on the blue and the violet - each measured on its own
     * fill, in its own theme.
     */
    @ParameterizedTest
    @EnumSource(Accent.class)
    @DisplayName("the ink on a filled accent button is legible on each palette's fill")
    void inkOnAccentIsLegible(Accent accent) throws IOException {
        Map<String, String> palette = palette(accent);
        String onAccent = palette.get("--on-accent");
        String base = palette.get("--accent-base");
        double ratio = contrast(onAccent, base);
        assertThat(ratio)
                .as("--on-accent (%s) on the %s fill (%s) measures %.2f : 1", onAccent, accent, base, ratio)
                .isGreaterThanOrEqualTo(AA);
    }

    /**
     * Accent-coloured text - which is also what a link is - on the page and on a card, per palette.
     *
     * <p>{@code --accent-text} is the knob: the raw accent is a fill colour (lime on a light page measures 1.2 : 1, the violet on a
     * dark one 2.6), and each palette says what its text form is - the accent itself, lightened towards white, or darkened towards
     * black. Half the assertion is the rule (a link takes the text token), half is the token clearing the line.
     */
    @ParameterizedTest
    @EnumSource(Accent.class)
    @DisplayName("accent-coloured text and links clear 4.5 : 1 on each palette's page and card")
    void accentTextIsLegible(Accent accent) throws IOException {
        assertThat(Files.readString(CSS, StandardCharsets.UTF_8))
                .as("the raw accent is a fill colour; a link takes the text token")
                .contains("a { color: var(--accent-text); text-decoration: none; }");

        Map<String, String> palette = palette(accent);
        String base = palette.get("--accent-base");
        String text = palette.get("--accent-text");
        assertThat(text).as("%s declares --accent-text", accent).isNotNull();
        String recipe = text.contains("--accent-ink") ? palette.get("--accent-ink") : text;
        String ink = recipe.startsWith("var(") ? base : resolveMix(recipe, base);

        for (String ground : new String[] {"--bg", "--surface", "--surface-2"}) {
            double ratio = contrast(ink, palette.get(ground));
            assertThat(ratio)
                    .as("%s: accent text (%s) on %s (%s) measures %.2f : 1", accent, ink, ground, palette.get(ground), ratio)
                    .isGreaterThanOrEqualTo(AA);
        }
    }

    /** Each palette's own text tokens, on its own page and cards: the neutrals are the dark or the light ones, but the ground is the palette's. */
    @ParameterizedTest
    @EnumSource(Accent.class)
    @DisplayName("every text colour clears 4.5 : 1 on each palette's own page and cards")
    void eachPaletteIsLegible(Accent accent) throws IOException {
        assertTextIsLegible(palette(accent), accent.id());
    }

    /** Every text token against both the page and a card, which are the two things text sits on. */
    private static void assertTextIsLegible(Map<String, String> palette, String theme) {
        String[] inks = {"--ink", "--ink-2", "--mut", "--mut2", "--danger-ink", "--ok"};
        String[] grounds = {"--bg", "--surface", "--surface-2"};

        for (String ink : inks) {
            String colour = palette.get(ink);
            assertThat(colour).as("%s theme declares %s as an opaque colour", theme, ink).isNotNull();
            for (String ground : grounds) {
                double ratio = contrast(colour, palette.get(ground));
                assertThat(ratio)
                        .as("%s theme: %s (%s) on %s (%s) measures %.2f : 1",
                                theme, ink, colour, ground, palette.get(ground), ratio)
                        .isGreaterThanOrEqualTo(AA);
            }
        }
    }

    /**
     * The hex and color-mix values declared in one {@code :root} block.
     *
     * <p>Read from the stylesheet rather than from a copy kept here, because a copy is a second
     * definition of the palette and would pass this test while the application shipped something
     * else.
     */
    private static Map<String, String> tokens(String selector) throws IOException {
        String css = Files.readString(CSS, StandardCharsets.UTF_8);
        int start = css.indexOf(selector);
        assertThat(start).as("the block %s exists", selector).isGreaterThan(-1);
        String block = css.substring(start, css.indexOf("\n}", start));

        Map<String, String> found = new LinkedHashMap<>();
        // Hex, a colour-mix recipe, or a plain alias of another token: --accent-text is written
        // var(--accent) on the dark theme and var(--accent-ink) on the light one, and the alias is the
        // thing being asserted about links, so it has to be readable here.
        Matcher m = Pattern.compile(
                        "(--[a-z0-9-]+):\\s*(#[0-9a-fA-F]{6}|color-mix\\([^;]+|var\\(--[a-z0-9-]+\\))\\s*;")
                .matcher(block);
        while (m.find()) {
            found.put(m.group(1), m.group(2).trim());
        }
        return found;
    }

    /**
     * {@code color-mix(in srgb, var(--accent) N%, black|white)} with a known accent, resolved.
     *
     * <p>Only this one shape, and it is the shape the accent's text variant is written in. An sRGB mix
     * of two opaque colours is a plain weighted average of the channels, which is what the browser
     * does — so the number this produces is the colour on screen, not an approximation of it.
     */
    private static String resolveMix(String recipe, String accent) {
        if (recipe.startsWith("#")) {
            return recipe;
        }
        Matcher m = Pattern.compile(
                "color-mix\\(in srgb, var\\(--accent\\) (\\d+)%, (black|white)\\)").matcher(recipe);
        assertThat(m.find()).as("a recipe this test knows how to resolve: %s", recipe).isTrue();

        double share = Integer.parseInt(m.group(1)) / 100.0;
        int other = "white".equals(m.group(2)) ? 255 : 0;
        int[] rgb = rgb(accent);
        return String.format("#%02x%02x%02x",
                Math.round(rgb[0] * share + other * (1 - share)),
                Math.round(rgb[1] * share + other * (1 - share)),
                Math.round(rgb[2] * share + other * (1 - share)));
    }

    /** The WCAG contrast ratio between two opaque colours, 1 : 1 to 21 : 1. */
    private static double contrast(String a, String b) {
        double first = luminance(a);
        double second = luminance(b);
        return (Math.max(first, second) + 0.05) / (Math.min(first, second) + 0.05);
    }

    /** Relative luminance, WCAG 2.1 definition. */
    private static double luminance(String hex) {
        int[] rgb = rgb(hex);
        double[] channels = new double[3];
        for (int i = 0; i < 3; i++) {
            double c = rgb[i] / 255.0;
            channels[i] = c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
        }
        return 0.2126 * channels[0] + 0.7152 * channels[1] + 0.0722 * channels[2];
    }

    private static int[] rgb(String hex) {
        String h = hex.replace("#", "");
        return new int[] {
            Integer.parseInt(h.substring(0, 2), 16),
            Integer.parseInt(h.substring(2, 4), 16),
            Integer.parseInt(h.substring(4, 6), 16),
        };
    }
}
