package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.security.Turnstiles;

/**
 * La verifica di Cloudflare sulla pagina di registrazione (21/11, Turnstile): accesa, il riquadro sta dentro al modulo,
 * sopra «Crea l'account», con la chiave pubblica e la lingua della pagina, e lo script viene da Cloudflare; spenta, la pagina
 * è quella di prima, senza niente di Cloudflare.
 */
class TheSignUpShowsTheCheckTest {

    @Test
    @DisplayName("accesa: il riquadro nel modulo, sopra il bottone, con la chiave e la lingua; lo script di Cloudflare")
    void onTheCheckIsInTheForm() {
        String page = new AuthPages(Turnstiles.at("http://127.0.0.1:9/siteverify", Duration.ofMillis(100)))
                .register(Map.of());

        Matcher form = Pattern.compile("<form class=\"auth-form\"[^>]*action=\"/register\".*?</form>", Pattern.DOTALL)
                .matcher(page);
        assertThat(form.find()).as("il modulo della registrazione").isTrue();
        String inside = form.group();
        Matcher check = Pattern.compile("<div[^>]*class=\"cf-turnstile[^\"]*\"[^>]*>").matcher(inside);
        assertThat(check.find()).as("il riquadro dentro al modulo, così il gettone parte con lui").isTrue();
        assertThat(check.group()).contains("data-sitekey=\"chiave-pubblica-di-prova\"").contains("data-language=\"it\"");
        assertThat(inside.indexOf("cf-turnstile")).as("sopra «Crea l'account»")
                .isLessThan(inside.indexOf("type=\"submit\""));
        assertThat(page).contains("<script src=\"https://challenges.cloudflare.com/turnstile/v0/api.js\" async defer>");
    }

    @Test
    @DisplayName("spenta: niente riquadro e niente script di Cloudflare, la pagina di prima")
    void offThePageIsAsBefore() {
        String page = new AuthPages().register(Map.of());

        assertThat(page).doesNotContain("cf-turnstile").doesNotContain("challenges.cloudflare.com");
    }
}
