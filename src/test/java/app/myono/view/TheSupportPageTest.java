package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.controller.PrivacyPolicyController;

/**
 * The public support page (02/01): the address the App Store card gives for help. Apple wants it to lead to a real way to
 * reach us, and whoever cannot sign in must be able to read how an account is deleted.
 */
class TheSupportPageTest {

    @Test
    @DisplayName("dice dove scrivere, come si cancella l'account e dove sono i documenti")
    void itSaysWhereToWrite() {
        assertThat(new PrivacyPolicyController().support()).isEqualTo("legal/support");

        String page = LayoutPages.render("legal/support", Map.of("privacyEmail", "info@myono.it"), false);
        assertThat(page).contains("href=\"mailto:info@myono.it\"", "Elimina il mio account", "href=\"/privacy-policy\"",
                "href=\"/terms\"", "viewport-fit=cover", "class=\"lp-nav\"");
        assertThat(page).doesNotContainIgnoringCase("beta", "android");
    }

    @Test
    @DisplayName("se c'è un indirizzo dell'assistenza, è quello")
    void theSupportAddressWins() {
        String page = LayoutPages.render("legal/support",
                Map.of("privacyEmail", "info@myono.it", "supportEmail", "aiuto@myono.it"), false);
        assertThat(page).contains("href=\"mailto:aiuto@myono.it\"").doesNotContain("mailto:info@myono.it");
    }
}
