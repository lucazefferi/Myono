package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.model.SupportedLanguage;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Italian by default, and one control to change it.
 *
 * <p>Asked for from production, and it is a product decision rather than a preference: the application
 * is built and used in Italian, so a new athlete has to find it in Italian. What made that fail was not
 * a missing translation — both bundles are complete — it was the fallback. The browser's
 * {@code Accept-Language} used to have a say, so a phone set to English opened the sign-in page in
 * English, which is the one screen where nobody yet knows there is a switch.
 *
 * <p>So: one constant decides, the resolver has a default locale (which is what takes the browser out
 * of the decision), and the switch is a flag in the top bar beside the colours.
 */
class LanguageSwitcherTest {

    private static final Path LAYOUT = Path.of("src/main/resources/templates/layout.html");
    private static final Path RESOLVER =
            Path.of("src/main/java/app/myono/config/SupportedLanguageLocaleResolver.java");
    private static final Path MIGRATION =
            Path.of("src/main/resources/db/migration/V41__italian_by_default.sql");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /**
     * One constant, read by everything that decides a language.
     *
     * <p>The locale resolver's fallback, a new account's {@code preferred_language}, and the instruction
     * telling the coach which language to answer in all come from here. That is why this assertion is
     * worth a test on its own: changing it is the whole feature, and nothing else has to be found.
     */
    @Test
    @DisplayName("the default language is Italian")
    void italianIsTheDefault() {
        assertThat(SupportedLanguage.DEFAULT).isEqualTo(SupportedLanguage.ITALIAN);
        assertThat(SupportedLanguage.DEFAULT.tag()).isEqualTo("it");
    }

    /**
     * And the browser does not get a vote.
     *
     * <p>{@code CookieLocaleResolver} falls back to {@code request.getLocale()} — the
     * {@code Accept-Language} header — only when no default locale is set. Setting one is therefore not
     * belt-and-braces: it is the line that decides whether an English phone sees Italian.
     */
    @Test
    @DisplayName("a default locale is set, so Accept-Language is not consulted")
    void theBrowsersHeaderIsNotConsulted() throws IOException {
        assertThat(read(RESOLVER))
                .contains("setDefaultLocale(SupportedLanguage.DEFAULT.toLocale())");
    }

    /** The column agrees, for the rows the application does not write itself. */
    @Test
    @DisplayName("a row inserted by hand also comes out Italian")
    void theColumnDefaultAgrees() throws IOException {
        assertThat(read(MIGRATION))
                .contains("ALTER COLUMN preferred_language SET DEFAULT 'it'");
    }

    /**
     * The language lives in the menu and in the footer, and no longer in the top bar.
     *
     * <p>It was a flag beside the colour control, and reported as looking arbitrary: <i>"ha senso
     * spostarli da qui? non mi piace molto come sono, sembrano messi a caso"</i>. Fair — the two
     * were not the same kind of thing. A theme is a preference about how you look at the
     * application and gets changed more than once; a language is a preference about who you are,
     * chosen once. Sitting side by side they claimed to be siblings.
     *
     * <p>Nothing was lost by removing it: both switches were already in the drawer and in the
     * footer, as words rather than as flags — which is the better label anyway, since Italian is
     * spoken outside Italy.
     *
     * <p>What this test pins is that the ways in still exist, because "moved" and "deleted" look
     * the same in a diff.
     */
    @Test
    @DisplayName("the language is switchable from the menu and the footer, not from the top bar")
    void theLanguageIsInTheMenuAndTheFooter() throws IOException {
        String layout = read(LAYOUT);

        assertThat(layout)
                .as("no flag control in the bar any more")
                .doesNotContain("<details class=\"language\">");

        for (SupportedLanguage language : SupportedLanguage.values()) {
            assertThat(layout)
                    .as("%s is still one link away", language)
                    .contains("th:href=\"@{''(lang='" + language.tag() + "')}\"");
        }
        assertThat(layout)
                .as("in the drawer")
                .contains("class=\"menu-langs\"")
                .as("and in the footer")
                .contains("class=\"footer-links\"");
    }

    /**
     * And the theme control is one round button, not a button with a coloured blob on it.
     *
     * <p>The accent swatch used to ride in the summary as well as inside the panel it opens. Two
     * drawings of the same choice, one of which could not be pressed to make it — which is what made
     * the bar read as three controls where there are two.
     */
    @Test
    @DisplayName("the appearance control shows the palette in use, and the palettes live inside its panel")
    void theThemeControlIsOneThing() throws IOException {
        String layout = read(LAYOUT);
        // Dal 10/12 un tondo solo, con Bento e Galassia nel pannello: il name che li apriva uno alla volta non serve più.
        String riassunto = layout.substring(
                layout.indexOf("<details class=\"appearance\">"),
                layout.indexOf("</summary>", layout.indexOf("<details class=\"appearance\">")));

        assertThat(riassunto)
                .as("the dot that says which palette is on - and no moon or sun: the light/dark switch is off (29/09)")
                .doesNotContain("icon-dark").doesNotContain("icon-light")
                .contains("class=\"swatch is-current\"")
                .as("the dot takes the accent in use, so it changes with it")
                .contains("th:classappend=\"'swatch-' + ${accent}\"");
        assertThat(layout)
                .as("the accents are still choosable, inside the panel")
                .contains("name=\"accent\"");
        assertThat(layout).contains("aria-label=#{appearance.open}");
        // 24/12, Luca: «Icona colore palette via da home e dentro menu laterale».
        int control = layout.indexOf("<details class=\"appearance\">");
        assertThat(control).as("in the head of the menu, before its X")
                .isGreaterThan(layout.indexOf("<div class=\"menu-head\""))
                .isLessThan(layout.indexOf("class=\"rbtn menu-close orb-x\""));
        assertThat(layout.substring(layout.indexOf("<nav class=\"top\""), layout.indexOf("</nav>")))
                .as("and no longer in the header").doesNotContain("appearance");
    }

    /**
     * And the panel it opens hangs over the page instead of landing inside the bar.
     *
     * <p>Broken once, by a tidy-up. The rule was written for two controls with their selectors
     * grouped — {@code .appearance .appearance-panel, .language .appearance-panel} — and removing
     * the language with a regular expression took the whole declaration block with the second line
     * of the group. The panel lost {@code position: absolute}, opened in the flow, and pushed the
     * logo and the swatches out across the middle of the page.
     *
     * <p>Nothing failed: the stylesheet was still valid CSS, because a selector followed by another
     * selector is a group and not an error. That is why this is asserted rather than assumed, and
     * why the rule now names one selector — a group cannot lose a member and keep its body.
     *
     * <p>The containing block moved once, on purpose: it used to be {@code .appearance} itself, and
     * the panel measured against a pill forty pixels wide at the right-hand edge of the bar — so it
     * grew leftwards and its left edge landed off a 390px screen. It was {@code nav.top} until 24/12, which is
     * capped at 520px and centred, and is the head of the menu since the control moved there. What this test has to
     * keep true is that <em>something</em> is positioned: with no positioned ancestor at all the
     * panel would measure against the viewport and span a desktop window end to end.
     */
    @Test
    @DisplayName("the theme panel opens over the menu, under its head, not inside the row of the control")
    void theThemePanelIsADropdown() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"),
                StandardCharsets.UTF_8);

        int regola = css.indexOf(".appearance .appearance-panel {");
        assertThat(regola).as("the panel has a rule of its own").isGreaterThan(0);

        String blocco = css.substring(regola, css.indexOf('}', regola));
        assertThat(blocco)
                .as("absolutely positioned under its own button, above everything else")
                .contains("position: absolute")
                .contains("top: calc(100% + 8px)")
                .contains("z-index: 40");
        // The header's bar until 24/12; the head of the menu since the control moved there.
        int head = css.indexOf(".menu-hero {");
        assertThat(css.substring(head, css.indexOf('}', head)))
                .as("and the head of the menu is the box it is positioned against")
                .contains("position: relative;");
        // Five palettes in one row of the menu's panel: a dot of 28 in a target of 44 (24/12).
        assertThat(css).containsPattern("\\.appearance-panel button\\.swatch \\{\\s*width: 28px;\\s*height: 28px;[^}]*padding: 8px;");
    }
}
