package app.koraei.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.koraei.model.SupportedLanguage;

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
    private static final Path FLAGS = Path.of("src/main/resources/templates/fragments/flags.html");
    private static final Path RESOLVER =
            Path.of("src/main/java/app/koraei/config/SupportedLanguageLocaleResolver.java");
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
     * The control: beside the colours, and a link per language.
     *
     * <p>Links rather than a form, because {@code ?lang=} is the switch the application already had —
     * the interceptor clamps it to a language we ship and {@code PersistLanguageInterceptor} writes it
     * onto the account, so a choice made here is remembered on the next device. A second mechanism would
     * have been a second thing to keep in step.
     */
    @Test
    @DisplayName("the flag control sits before the colour control and switches by ?lang=")
    void theControlIsInTheBar() throws IOException {
        String layout = read(LAYOUT);

        int language = layout.indexOf("<details class=\"language\">");
        int appearance = layout.indexOf("<details class=\"appearance\">");
        assertThat(language).as("the control exists").isGreaterThan(0);
        assertThat(language).as("and comes before the colours, which is where it was asked for")
                .isLessThan(appearance);

        assertThat(layout).contains("th:href=\"@{''(lang=${choice.tag()})}\"");
        assertThat(layout)
                .as("drawn from the enum, so a third language needs no change here")
                .contains("th:each=\"choice : ${languages}\"");
    }

    /**
     * Both flags exist, and neither is the only thing that says what it means.
     *
     * <p>A flag is a poor label for a language — Italian is spoken outside Italy, English is not
     * England's alone — so the panel names both in words and the control carries an aria-label. The
     * colours are what make it findable, not what makes it understood.
     */
    @Test
    @DisplayName("both flags are drawn, and both languages are named in words")
    void theFlagsAreLabelled() throws IOException {
        String flags = read(FLAGS);
        for (SupportedLanguage language : SupportedLanguage.values()) {
            assertThat(flags).as("a flag for %s", language)
                    .contains("th:case=\"'" + language.tag() + "'\"");
        }

        assertThat(read(LAYOUT))
                .contains("aria-label=#{language.open}")
                .contains("th:text=\"#{'language.' + ${#strings.toLowerCase(choice.name())}}\"");
    }
}
