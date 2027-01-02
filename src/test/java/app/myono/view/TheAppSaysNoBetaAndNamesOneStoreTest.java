package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Inside the app nothing says «beta» and no page names the other platform (02/01, for the App Store: Apple accepts no beta
 * and refuses an app that names Android). The site in a browser keeps its words.
 *
 * <p>The pages are rendered, and the bundle is read whole: a sentence that says one of those words has a twin for the app
 * ({@code .app}, {@code .ios}), or is in {@link #NEVER_IN_THE_IPHONE_APP} with the reason.
 */
class TheAppSaysNoBetaAndNamesOneStoreTest {

    private static final Pattern WORDS = Pattern.compile("(?i:beta|android|google|testflight|play store)|Health Connect");

    /** Prefixes of keys the iPhone app never draws, and why. */
    private static final List<String> NEVER_IN_THE_IPHONE_APP = List.of(
            "landing.",                 // the site's shop window: the app opens on its own entrance
            "admin.",                   // the admin pages
            "tester.",                  // the tester path, off (app.tester.gate)
            "guide.", "install.",       // how to install the app: hidden inside it
            "signup.phone.",            // «which phone?»: not asked inside the app
            "brand.beta",               // the tag beside the mark, hidden inside the app
            "signup.terms.beta",        // the line of the sign-up, hidden inside the app
            "source.", "nudge.workoutDone.from.", // where a datum came from: said only of data that came from there
            "story.unavailable",        // sent by the Android bridge only
            "health.unavailable", "health.denied.how", "health.openSettings", // the Health Connect twins: health-sync.js picks .ios on iPhone
            "plans.");                  // the page of the plans: left as it is (Luca, 02/01), an open point for the App Store

    @Test
    @DisplayName("l'iscrizione nell'app non dice «beta»; nel browser sì, come prima")
    void theSignUpInTheApp() {
        AuthPages pages = new AuthPages();
        assertThat(LayoutPages.main(pages.registerInTheApp())).doesNotContainIgnoringCase("beta", "android")
                .doesNotContain("data-signup-step=\"promessa\"").contains("le condizioni d&#39;uso", "novità e domande su Myono");
        assertThat(LayoutPages.main(pages.register(Map.of()))).contains("È una beta.");
    }

    @Test
    @DisplayName("la barra in alto dell'app non ha «Beta», e il menu non ha «Il test» finché il percorso è spento")
    void theChromeInTheApp() {
        String inTheApp = LayoutPages.render("user/plans", Map.of("nativeApp", true), true);
        assertThat(inTheApp).contains("class=\"logo\"").doesNotContain("beta-tag").doesNotContain("href=\"/il-test\"");
        String inABrowser = LayoutPages.render("user/plans", Map.of("testerPath", true), true);
        assertThat(inABrowser).contains("beta-tag").contains("href=\"/il-test\"");
    }

    @Test
    @DisplayName("ogni frase che dice beta o nomina Android ha la sua gemella per l'app, o non si disegna su iPhone")
    void everySentenceHasItsTwin() throws IOException {
        for (String bundle : List.of("messages_it.properties", "messages.properties")) {
            Properties messages = new Properties();
            try (var in = new InputStreamReader(getClass().getResourceAsStream("/" + bundle), StandardCharsets.UTF_8)) {
                messages.load(in);
            }
            List<String> alone = new ArrayList<>();
            for (String key : messages.stringPropertyNames()) {
                String value = messages.getProperty(key);
                boolean twin = key.endsWith(".app") || key.endsWith(".ios");
                if (twin) {
                    assertThat(value).as(bundle + " " + key).doesNotContainPattern(WORDS);
                    continue;
                }
                if (!WORDS.matcher(value).find() || NEVER_IN_THE_IPHONE_APP.stream().anyMatch(key::startsWith)) {
                    continue;
                }
                String stem = key.endsWith(".web") || key.endsWith(".android") ? key.substring(0, key.lastIndexOf('.')) : key;
                if (!messages.containsKey(stem + ".app") && !messages.containsKey(stem + ".ios")) {
                    alone.add(key);
                }
            }
            assertThat(alone).as(bundle + ": una frase che l'app per iPhone disegnerebbe con «beta» o con Android").isEmpty();
        }
    }
}
