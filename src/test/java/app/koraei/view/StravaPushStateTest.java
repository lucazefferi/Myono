package app.koraei.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Saying on the page whether Strava is pushing.
 *
 * <p>Until this line existed the answer was in the server log and nowhere else. An athlete whose
 * workouts only appeared after they pressed "Sincronizza ora" could not tell that from a quiet
 * week, and the setting that turns pushing on belongs to whoever runs the deployment, not to them —
 * so from inside the application a switched-off feature and a broken one looked identical.
 */
class StravaPushStateTest {

    private static final Path CARD = Path.of("src/main/resources/templates/fragments/strava-card.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static Properties messages(String suffix) throws IOException {
        Properties bundle = new Properties();
        try (var in = Files.newInputStream(
                Path.of("src/main/resources/messages" + suffix + ".properties"))) {
            bundle.load(new java.io.InputStreamReader(in, StandardCharsets.UTF_8));
        }
        return bundle;
    }

    @Test
    @DisplayName("the card says which of the two states it is in")
    void bothStatesAreRendered() throws IOException {
        String card = read(CARD);

        assertThat(card).contains("${stravaPushActive}");
        assertThat(card).contains("#{strava.push.on}").contains("#{strava.push.off}");
        assertThat(card)
                .as("shown inside the connected block: there is nothing to say before an account is linked")
                .containsPattern("(?s)stravaConnection != null.*strava-push");
    }

    /**
     * A {@code title=} attribute is an explanation nobody on a phone can reach — there is no hover
     * on a touch screen. The application already has a disclosure for this, the "?" used on the
     * readiness ring, and it taps open.
     */
    @Test
    @DisplayName("the explanation is a tappable disclosure, not a hover tooltip")
    void theTooltipWorksOnATouchScreen() throws IOException {
        String card = read(CARD);

        assertThat(card).containsPattern("<details class=\"explain strava-push\"");
        assertThat(card).contains("explain-mark").contains("explain-body");
        assertThat(card)
                .as("title= is invisible on the device most athletes use")
                .doesNotContain("title=#{strava.push");
    }

    /** Both states, both languages, with the explanation each of them needs. */
    @Test
    @DisplayName("every wording exists in Italian and in English")
    void theWordingIsTranslated() throws IOException {
        for (String suffix : new String[] {"", "_it"}) {
            Properties bundle = messages(suffix);
            for (String key : new String[] {
                "strava.push.on", "strava.push.on.explain",
                "strava.push.off", "strava.push.off.explain"}) {
                assertThat(bundle.getProperty(key))
                        .as("%s in messages%s.properties", key, suffix)
                        .isNotBlank();
            }
        }
    }

    /**
     * "Off" is not an error, it is slower. Telling somebody in red that their perfectly working
     * connection is broken would be worse than saying nothing, so the dot is muted rather than red
     * and the words carry the meaning on their own.
     */
    @Test
    @DisplayName("neither state is dressed as a failure")
    void offIsNotAnError() throws IOException {
        String card = read(CARD);
        String css = read(CSS);

        assertThat(card)
                .as("the push line is not an alert")
                .doesNotContain("alert-error\" th:unless=\"${stravaPushActive}");
        assertThat(css).contains(".push-dot");
        assertThat(css)
                .as("decoration: the words next to it already say the state")
                .doesNotContain(".push-dot::after { content:");
        assertThat(card).containsPattern("class=\"push-dot\"[^>]*aria-hidden");
    }

    /**
     * The athlete is told what it means for them, not which environment variable is missing. The
     * "off" text has to say the one thing they need to know: nothing is lost, press the button.
     */
    @Test
    @DisplayName("the off explanation reassures rather than blames")
    void theOffTextIsAboutTheAthlete() throws IOException {
        String off = messages("_it").getProperty("strava.push.off.explain");

        assertThat(off).contains("Sincronizza ora");
        assertThat(off).contains("Non stai perdendo niente");
        assertThat(off)
                .as("an athlete cannot act on a variable name and should not be shown one")
                .doesNotContain("APP_PUBLIC_BASE_URL")
                .doesNotContain("STRAVA_");
    }
}
