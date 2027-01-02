package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The app's first screen for who is not signed in (02/01): the two ways in, and nothing of the shop window.
 *
 * <p><b>Before</b> the app opened on the site's landing: the prices of a Pro nobody can buy yet, «Beta», Android and «the
 * app arrives soon» read inside the app - the first screen App Review meets.
 */
class TheAppOpensOnItsOwnDoorTest {

    private static final String PAGE = LayoutPages.render("auth/entrance", Map.of("footerHidden", true), false);

    @Test
    @DisplayName("ci sono le due porte, le condizioni e l'informativa, e la lingua")
    void theTwoWaysInAreThere() {
        String main = LayoutPages.main(PAGE);

        assertThat(main).contains("href=\"/register?passo=sport\"", "href=\"/login\"", "href=\"/privacy-policy\"",
                "href=\"/terms\"", "href=\"/?lang=en\"", "Corsa, palestra e recupero in un piano solo.");
        assertThat(main.split("class=\"btn btn-primary", -1)).as("una sola azione in evidenza").hasSize(2);
    }

    @Test
    @DisplayName("niente prezzi, piani, beta o Android, e il pie' di pagina non si vede")
    void nothingOfTheShopWindow() {
        assertThat(LayoutPages.main(PAGE)).doesNotContain("\u20ac").doesNotContainIgnoringCase("beta", "android", "health connect",
                "gratis", "pro ");
        assertThat(PAGE).doesNotContain("beta-tag").contains("class=\"site-footer is-bare\"");
    }
}
