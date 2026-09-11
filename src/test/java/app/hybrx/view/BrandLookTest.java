package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.hybrx.model.Accent;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The application's own face: the mark, the training icons, and the room behind the page.
 *
 * <p>Asked for in these words — replicate the official logo with a variant per palette, put the
 * training icons in the light blue of the logo, and give the background some personality instead of
 * one flat colour. What follows pins the parts of that which are quietly easy to break.
 *
 * <p>Three of them cost real debugging and are the reason this file exists rather than a screenshot
 * in a chat: a second brand colour that exists on one palette and not the others paints a mark half
 * in a colour the athlete never chose; {@code background-clip: text} with no fallback deletes the
 * letters it is applied to where it is unsupported; and {@code stop-color="var(--accent)"} as an SVG
 * presentation attribute is not honoured by every engine, whose fallback is black — an invisible mark
 * on a black bar.
 */
class BrandLookTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path LAYOUT = Path.of("src/main/resources/templates/fragments/brand.html");
    private static final Path ICONS = Path.of("src/main/resources/templates/fragments/icons.html");
    private static final Path DARK = Path.of("src/main/resources/static/img/arena-dark.svg");
    private static final Path LIGHT = Path.of("src/main/resources/static/img/arena-light.svg");

    /**
     * Every palette declares its own second colour.
     *
     * <p>The mark is a gradient from the accent to a cooler cousin of it. One missing value does not
     * fail anything: {@code var(--accent-2)} simply resolves to whatever the default set, so a green
     * athlete gets a mark that fades into the pink one — the same defect as the volume bars, in the
     * one place that is on every single screen.
     */
    @ParameterizedTest
    @DisplayName("every accent declares its own second brand colour")
    @EnumSource(Accent.class)
    void everyAccentHasASecondColour(Accent accent) throws IOException {
        String css = read(CSS);

        if (accent == Accent.PINK) {
            // The default, so it is declared on :root rather than under a data-accent selector.
            assertThat(css).contains("--accent-2: #4cc9f0;");
            return;
        }
        int start = css.indexOf(":root[data-accent=\"" + accent.messageSuffix() + "\"]");
        assertThat(start).as("the palette is declared at all").isGreaterThan(0);
        assertThat(css.substring(start, css.indexOf('}', start)))
                .as("and it sets both ends of the gradient, not only the accent")
                .contains("--accent-base:")
                .contains("--accent-2:");
    }

    /**
     * The ring is one SVG whose gradient reads the palette, coloured from the stylesheet.
     *
     * <p>Not from {@code stop-color="var(--accent)"} on the element: var() inside an SVG presentation
     * attribute is not substituted by every engine, and where it is not the stop falls back to black.
     * A black ring on a near-black bar is no mark at all.
     */
    @Test
    @DisplayName("the mark's gradient is coloured from the stylesheet, not from a presentation attribute")
    void theRingReadsThePalette() throws IOException {
        String layout = read(LAYOUT);
        String css = read(CSS);

        assertThat(layout)
                .contains("<linearGradient id=\"markRing\"")
                .contains("stroke=\"url(#markRing)\"")
                .as("the stops carry classes and no colour of their own")
                .contains("class=\"mark-stop-foot\"")
                .contains("class=\"mark-stop-head\"");
        // Asserted on the <stop> elements rather than on the whole file: the comment beside them
        // names the mistake it is avoiding, so a plain doesNotContain("stop-color=\"var(") over the
        // template matches the explanation and fails on a correct file. Cost a run to notice.
        assertThat(layout.replaceAll("(?s)<!--.*?-->", ""))
                .as("a var() in a presentation attribute is the bug this avoids")
                .doesNotContain("stop-color=\"var(");
        // Il colore di ogni fermata, letto nel blocco che la dichiara invece che come riga esatta:
        // le tre regole sono raggruppate, perche' l'anello, il riquadro e l'anello della condizione
        // portano la stessa corsa e una riga per ciascuno sarebbe la stessa cosa scritta nove volte.
        // Quello che va tenuto fermo e' la mappatura, non la formattazione.
        assertThat(stopColourOf(css, ".logo-ring .mark-stop-foot"))
                .as("and from the mark's own tokens, not from the athlete's chosen accent")
                .isEqualTo("var(--mark-1)");
        assertThat(stopColourOf(css, ".logo-ring .mark-stop-mid")).isEqualTo("var(--mark-2)");
        assertThat(stopColourOf(css, ".logo-ring .mark-stop-head")).isEqualTo("var(--mark-3)");
    }

    /**
     * The word is mixed case, one gradient runs across all of it, and that gradient cannot cost the
     * letters.
     *
     * <p>The run belongs to the word and not to its last two letters. It used to be the head of the
     * word in the ink colour and its tail in a gradient, which is a different mark from the one the
     * brand uses — there the pink starts at the first letter, holds across the opening, turns violet
     * in the middle and arrives blue at the end.
     *
     * <p>{@code background-clip: text} needs the text's own colour to be transparent, and that is a
     * one-way door: where the property is unsupported, transparent letters are invisible letters. So
     * the colour is set first and cleared only inside {@code @supports}, which leaves a solid brand
     * pink as the fallback rather than nothing at all.
     */
    @Test
    @DisplayName("one gradient runs across the whole word, and it degrades to a flat brand pink")
    void theWordIsSafeToClip() throws IOException {
        String layout = read(LAYOUT);
        String css = read(CSS);

        assertThat(layout)
                .as("the official mark is Hybrx; the application was shouting it")
                .contains("Hyb<span class=\"logo-accent\">rx</span>");
        assertThat(css)
                .as("the flat colour comes first, outside the guard")
                .contains(".logo-word {\n  color: var(--mark-1);");
        assertThat(css)
                .as("and the ligature declares no background: a background on the child would be "
                        + "clipped to the child's text and restart the run at the \u00e6")
                .contains(".logo-accent { color: inherit; }");

        int guard = css.indexOf("@supports (background-clip: text) or (-webkit-background-clip: text) {\n  .logo-word");
        assertThat(guard).as("the clip is guarded at all").isGreaterThan(0);
        assertThat(css.substring(guard, css.indexOf("\n}", guard)))
                .contains("color: transparent")
                .as("the run crosses the whole word, with the pink held over its opening")
                .contains("var(--mark-1) 30%");
    }

    /**
     * On the page the mark follows the athlete's accent; in a file it cannot and does not.
     *
     * <p>Asked for directly: <i>"quando cambio colore voglio che anche il logo si adegui al nuovo
     * colore"</i>, and pointing at the footer, which already did. It reverses an earlier decision,
     * and the trade is worth stating: a logo that changes is a weaker logo, because recognition is
     * built on it being the same everywhere. What it buys is a header that stops being the one
     * element ignoring a choice the athlete just made.
     *
     * <p>The split is the point of this test. Inside the page the three mark tokens are derived from
     * the accent, so the header, the footer and the page headings move together. Outside it —
     * /img/hybrx-logo.svg and /favicon.svg — the colours stay written out, because those files are
     * fetched on their own with no stylesheet around them: a var() there resolves to black, and the
     * printed mark and the browser tab have no athlete to ask.
     */
    @Test
    @DisplayName("the mark takes the accent on the page and keeps its own colours in a file")
    void theMarkFollowsTheAccentOnScreen() throws IOException {
        String css = read(CSS);

        assertThat(css)
                .as("the three mark tokens are derived from the accent, not written out")
                .contains("--mark-1: var(--accent);")
                .contains("--mark-3: var(--accent-2);");
        assertThat(css)
                .as("and the middle is mixed, so a fifth accent needs no fifth line")
                .contains("--mark-2: color-mix(in srgb, var(--accent) 50%, var(--accent-2));");
        assertThat(css)
                .as("the header ends up drawing the same run as the footer, which already themed")
                .contains("linear-gradient(100deg, var(--accent) 35%, var(--accent-2))");

        String file = read(Path.of("src/main/resources/static/img/hybrx-logo.svg"));
        String favicon = read(Path.of("src/main/resources/static/favicon.svg"));
        for (String colour : new String[] {"#ff2d95", "#6ea8ff"}) {
            assertThat(file).as("the vector file uses %s", colour).contains(colour);
            assertThat(favicon).as("the favicon uses %s", colour).contains(colour);
        }
        // Comments stripped first: the note beside the gradient names the mistake it is avoiding,
        // so a plain doesNotContain over the file matches the explanation and fails on a correct one.
        // The same trap the ring test above walked into once.
        assertThat(favicon.replaceAll("(?s)<!--.*?-->", ""))
                .as("a favicon has no stylesheet around it, so a var() would resolve to black")
                .doesNotContain("var(--");
        assertThat(file)
                .as("and the word is outlines, so the file needs no font installed")
                .contains("<path d=")
                .doesNotContain("<text");
    }

    /**
     * The two icons that mean "a workout" take the second brand colour, as a family.
     *
     * <p>Through a tint token rather than a colour alone, and that is the part worth pinning. Written
     * as {@code .ico-training { color: ... }} it looked right in review and painted nothing: {@code
     * .card-title-row > .ico} and {@code .metric-label > .ico} are more specific, and between them
     * they cover most of the icons on the dashboard. Found by reading the computed colour in a
     * browser — every source-level rule about it was satisfied.
     */
    @Test
    @DisplayName("the training icons take the second brand colour, wherever they land")
    void trainingIconsAreTinted() throws IOException {
        String css = read(CSS);

        assertThat(css).contains("--ico-tint: var(--accent-2);");
        assertThat(css)
                .as("an icon with no tint set keeps the accent it always had")
                .contains(".card-title-row > .ico {\n  flex: 0 0 auto;\n  width: 21px;\n"
                        + "  height: 21px;\n  color: var(--ico-tint, var(--accent));\n}");
        // Every rule that paints an icon with the accent has to read the tint, or a training icon in
        // that position silently goes back to the accent. Counted rather than named, so a new one
        // added tomorrow is noticed here.
        assertThat(css.split("> \\.ico[ ,{][^}]*?color: var\\(--accent\\)", -1).length - 1)
                .as("no icon rule paints the raw accent without honouring the tint")
                .isZero();
        assertThat(read(ICONS))
                .as("both of them: the watch heartbeat and the barbell")
                .contains("th:case=\"'session'\" class=\"ico ico-training\"")
                .contains("th:case=\"'gym'\" class=\"ico ico-training\"");
    }

    /**
     * There is one logo, and every page renders the same one.
     *
     * <p>Reported from production with a photograph of the sign-in page. The bar drew the mark inline —
     * ring, the word's head in ink and its tail in a gradient — while the five pages that have no bar
     * drew the word alone with a gradient across all of it: no ring, and the head in the accent. Two
     * logos for one brand, and the one every visitor meets first was the wrong one.
     *
     * <p>So the markup lives in {@code fragments/brand} and both render it; the stylesheet decides the
     * size. The assertion that matters most is the last one: the hero must not put a gradient of its own
     * across the whole lockup, because {@code background-clip: text} needs transparent text and would
     * take the whole word with it.
     */
    @Test
    @DisplayName("one logo, rendered by the bar and by every page without a bar")
    void everyWordmarkMatchesTheMark() throws IOException {
        assertThat(read(Path.of("src/main/resources/templates/layout.html")))
                .as("the bar renders the fragment rather than a copy of it")
                .contains("~{fragments/brand :: mark}");

        for (String page : new String[] {"auth/login", "auth/register",
                "error/403", "error/404", "error/500"}) {
            assertThat(read(Path.of("src/main/resources/templates/" + page + ".html")))
                    .as("%s has no top bar, so the logo goes in its hero", page)
                    .contains("<h1 class=\"brand\">")
                    .contains("~{fragments/brand :: mark}");
        }

        String css = read(CSS);
        int hero = css.indexOf(".brand {");
        assertThat(hero).isGreaterThan(0);
        assertThat(css.substring(hero, css.indexOf('}', hero)))
                .as("a lockup, laid out as one - ring, gap, word")
                .contains("display: flex")
                .as("and no gradient across the whole of it, or the word goes transparent with it")
                .doesNotContain("background-clip");

        // The footer keeps its clipped word, and its flat colour still has to come first.
        int flat = css.indexOf(".footer-logo {\n");
        int clipped = css.indexOf("  .footer-logo {\n");
        assertThat(flat).isGreaterThan(0);
        assertThat(clipped).as("the footer's gradient overrides its own flat colour").isGreaterThan(flat);
    }

    /**
     * The artwork behind the page: present, quiet, and unable to take a tap.
     *
     * <p>Drawn rather than photographed — five kilobytes against three hundred on a phone over 4G,
     * and nothing in the repository whose licence we would have to prove. The size assertion is the
     * one that keeps that true: the day somebody swaps in a JPEG, this fails.
     */
    @Test
    @DisplayName("both themes have their own artwork, and it stays out of the way")
    void theRoomBehindThePage() throws IOException {
        String css = read(CSS);

        assertThat(Files.exists(DARK) && Files.exists(LIGHT)).isTrue();
        assertThat(Files.size(DARK)).as("vector, and small enough to be free").isLessThan(20_000L);
        assertThat(Files.size(LIGHT)).isLessThan(20_000L);

        int rule = css.indexOf("body::after {");
        assertThat(rule).isGreaterThan(0);
        String body = css.substring(rule, css.indexOf('}', rule));
        assertThat(body)
                .contains("url(\"/img/arena-dark.svg\")")
                .as("a decoration that can be tapped swallows a tap meant for a card")
                .contains("pointer-events: none")
                .as("behind the page, not over it")
                .contains("z-index: -1");
        assertThat(css)
                .as("the light theme gets the daylight version, not the dark one lightened")
                .contains(":root[data-theme=\"light\"] body::after {");
    }

    /**
     * Nothing in either drawing is loud.
     *
     * <p>The rule the artwork lives by: if you notice it, it is too strong. Held here by reading the
     * opacities out of the files — every white in them is at or under 10%, so text on top keeps the
     * contrast it was measured at.
     */
    @Test
    @DisplayName("no shape in the artwork is drawn above a whisper")
    void theArtworkIsAWhisper() throws IOException {
        for (Path file : new Path[] {DARK, LIGHT}) {
            String svg = read(file);
            java.util.regex.Matcher m =
                    java.util.regex.Pattern.compile("(?:stop-)?opacity=\"([0-9.]+)\"").matcher(svg);
            int shapes = 0;
            while (m.find()) {
                double value = Double.parseDouble(m.group(1));
                shapes++;
                // The black vignette is the one exception and it darkens rather than lights: it
                // deepens the existing background at the edges, which is what makes the middle read
                // as lit. Whites are the ones that eat contrast.
                boolean isBlack = svg.lastIndexOf("#000000", m.start()) > svg.lastIndexOf("#ffffff", m.start());
                assertThat(value)
                        .as("%s: %s is above a whisper", file.getFileName(), m.group())
                        .isLessThanOrEqualTo(isBlack ? 0.6 : 0.10);
            }
            assertThat(shapes).as("%s has shapes to check", file.getFileName()).isGreaterThan(4);
        }
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }
    /**
     * Il colore dichiarato per una fermata del gradiente, qualunque sia il gruppo in cui sta.
     *
     * <p>Legge il blocco che contiene quel selettore invece di pretendere una riga scritta in un
     * modo solo: le fermate sono condivise fra i tre disegni che portano la corsa del marchio, e un
     * test che pretende la formattazione si rompe al primo raggruppamento senza che niente sia
     * cambiato davvero.
     */
    private static String stopColourOf(String css, String selector) {
        int at = css.indexOf(selector);
        assertThat(at).as("%s is declared somewhere", selector).isGreaterThan(0);
        String block = css.substring(at, css.indexOf('}', at));
        int colour = block.indexOf("stop-color:");
        assertThat(colour).as("%s sets a stop-color", selector).isGreaterThan(0);
        return block.substring(colour + "stop-color:".length(), block.indexOf(';', colour)).strip();
    }

}
