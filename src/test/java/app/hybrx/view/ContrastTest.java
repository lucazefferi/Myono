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
     * The four accent bases, which is what a filled button's ink has to be legible on.
     *
     * <p>Pink is read from the stylesheet rather than written here. It was written here, as
     * {@code #ff1e8e}, and the day it was retuned to match the delivered mark this file still held
     * the old value: the suite went on measuring a colour the application no longer ships, and
     * passed. The other three are under {@code [data-accent]} selectors this file does not parse, so
     * they stay literal — and they are pinned by {@link app.hybrx.model.AccentTest}, which fails if
     * one of them moves.
     */
    private static Map<String, String> accents() throws IOException {
        Map<String, String> accents = new LinkedHashMap<>();
        accents.put("pink", tokens(":root {").get("--accent-base"));
        accents.put("green", "#2bff88");
        accents.put("orange", "#ff7a1a");
        accents.put("tiffany", "#2ee6df");
        assertThat(accents.get("pink")).as("the default base is a hex in :root").isNotNull();
        return accents;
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
     * The ink written on a filled accent button, against all four fills.
     *
     * <p>One value serves both themes and every accent, which is only defensible while it is legible
     * on the brightest and the deepest of them. The stylesheet claims 5.7 to 15.5; this is that claim,
     * checked.
     */
    @Test
    @DisplayName("the ink on a filled accent button is legible on all four accents")
    void inkOnAccentIsLegible() throws IOException {
        Map<String, String> dark = tokens(":root {");
        String onAccent = dark.get("--on-accent");

        accents().forEach((name, base) -> {
            double ratio = contrast(onAccent, base);
            assertThat(ratio)
                    .as("--on-accent (%s) on the %s accent (%s) measures %.2f : 1",
                            onAccent, name, base, ratio)
                    .isGreaterThanOrEqualTo(AA);
        });
    }

    /**
     * Accent-coloured text, which is the one place the accent has to be read rather than seen.
     *
     * <p>{@code --accent-ink} exists for exactly this: the raw accent is a fill colour, and neon green
     * on white measures 1.4 : 1. Each theme derives its own — lightened on black, darkened on white —
     * and both have to clear the line on the surface they belong to, for every accent the athlete can
     * choose.
     */
    @Test
    @DisplayName("accent-coloured text clears 4.5 : 1 in both themes, for every accent")
    void accentTextIsLegible() throws IOException {
        for (String theme : new String[] {"dark", "light"}) {
            Map<String, String> palette =
                    tokens("dark".equals(theme) ? ":root {" : ":root[data-theme=\"light\"] {");
            String recipe = palette.get("--accent-ink");
            String surface = palette.get("--surface");

            accents().forEach((name, base) -> {
                String ink = resolveMix(recipe, base);
                double ratio = contrast(ink, surface);
                assertThat(ratio)
                        .as("%s theme: --accent-ink for %s resolves to %s on %s and measures %.2f : 1",
                                theme, name, ink, surface, ratio)
                        .isGreaterThanOrEqualTo(AA);
            });
        }
    }

    /**
     * Links, in both themes, for every accent the athlete can choose.
     *
     * <p>This is the one that found a real defect, and it found it only because it reads the rule that
     * paints a link rather than the palette. {@code --accent-text} was correct in both themes and
     * simply unused: {@code a} took {@code var(--accent)}, so on a light page every link in the
     * application measured 1.23 : 1 for the green accent, 1.44 for Tiffany, 2.42 for the orange and
     * 3.34 for the pink. The stylesheet had the diagnosis and the cure written down beside the light
     * palette; nobody had turned the knob.
     *
     * <p>So the assertion is in two halves, and both matter: the rule reads the text token, and the
     * token clears the line for all four accents on both surfaces.
     */
    @Test
    @DisplayName("a link is legible in both themes, for every accent")
    void linksAreLegible() throws IOException {
        assertThat(Files.readString(CSS, StandardCharsets.UTF_8))
                .as("the raw accent is a fill colour; text takes the text token")
                .contains("a { color: var(--accent-text); text-decoration: none; }");

        for (String theme : new String[] {"dark", "light"}) {
            Map<String, String> palette =
                    tokens("dark".equals(theme) ? ":root {" : ":root[data-theme=\"light\"] {");
            String recipe = palette.get("--accent-text");
            assertThat(recipe).as("%s theme declares --accent-text", theme).isNotNull();
            // Dark says var(--accent); light says var(--accent-ink), which is itself a mix recipe.
            String resolved = recipe.contains("--accent-ink") ? palette.get("--accent-ink") : recipe;

            for (String ground : new String[] {"--bg", "--surface"}) {
                accents().forEach((name, base) -> {
                    String ink = resolved.startsWith("var(") ? base : resolveMix(resolved, base);
                    double ratio = contrast(ink, palette.get(ground));
                    assertThat(ratio)
                            .as("%s theme: a %s link (%s) on %s measures %.2f : 1",
                                    theme, name, ink, ground, ratio)
                            .isGreaterThanOrEqualTo(AA);
                });
            }
        }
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
