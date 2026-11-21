package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.security.SignInCheck;
import app.myono.security.Turnstiles;

/**
 * La verifica di Cloudflare sulla pagina d'accesso (21/11): solo quando il prossimo invio la deve portare, cioè quando la
 * rete ha speso i dieci accessi liberi del quarto d'ora ({@link SignInCheck}). Allora il riquadro sta dentro al modulo,
 * sopra «Accedi», con la chiave e la lingua; prima, la pagina è quella di sempre.
 */
class TheSignInShowsTheCheckTest {

    @Test
    @DisplayName("oltre i dieci: il riquadro nel modulo, sopra «Accedi», con la chiave e la lingua; lo script di Cloudflare")
    void pastTheFreeOnesTheCheckIsInTheForm() {
        String page = pages("chiave-pubblica-di-prova").login(Map.of());

        Matcher form = Pattern.compile("<form class=\"auth-form\"[^>]*action=\"/login\".*?</form>", Pattern.DOTALL)
                .matcher(page);
        assertThat(form.find()).as("il modulo dell'accesso").isTrue();
        String inside = form.group();
        Matcher check = Pattern.compile("<div[^>]*class=\"cf-turnstile[^\"]*\"[^>]*>").matcher(inside);
        assertThat(check.find()).as("il riquadro dentro al modulo, così il gettone parte con lui").isTrue();
        assertThat(check.group()).contains("data-sitekey=\"chiave-pubblica-di-prova\"").contains("data-language=\"it\"");
        assertThat(inside.indexOf("cf-turnstile")).as("sopra «Accedi»").isLessThan(inside.indexOf("type=\"submit\""));
        assertThat(page).contains("<script src=\"https://challenges.cloudflare.com/turnstile/v0/api.js\" async defer>");
    }

    @Test
    @DisplayName("entro i dieci, o con la verifica spenta: niente di Cloudflare, la pagina di sempre")
    void withinTheFreeOnesThePageIsAsBefore() {
        String page = pages("").login(Map.of());

        assertThat(page).doesNotContain("cf-turnstile").doesNotContain("challenges.cloudflare.com");
    }

    private static AuthPages pages(String siteKey) {
        SignInCheck check = mock(SignInCheck.class);
        when(check.siteKeyFor(any())).thenReturn(siteKey);
        return new AuthPages(Turnstiles.off(), check);
    }
}
