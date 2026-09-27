package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * L'accesso, il mock 50 (taglio 10, 27/09), reso dal controller vero da anonimi ({@link AuthPages}).
 *
 * <p><b>Prima</b> il titolo era il marchio, un {@code <h1>} con dentro il logo, e sotto una tessera «Bentornato»:
 * la pagina non sa chi sta entrando, e «Bentornato» sbagliava metà delle volte. Gli avvisi erano cinque blocchi
 * indipendenti, e {@code ?error&expired} ne mostrava due. Ora: il marchio in un {@code <div>} che porta alla
 * vetrina, il titolo «Ciao di nuovo», un avviso solo, i campi sulla pagina senza tessera (T10-D10), la riga di
 * «Mantieni l'accesso» con il suo perché e la casella spenta (T10-D9), la lingua in uso detta e non premibile.
 */
class TheSignInReadsLikeTheMockTest {

    @Test
    @DisplayName("il marchio porta alla vetrina, il titolo è «Ciao di nuovo», nessuna tessera")
    void theHeadIsTheMocks() {
        String main = LayoutPages.main(new AuthPages().login(Map.of()));
        assertThat(main).contains("<div class=\"brand auth-mark\">").contains("href=\"/\"");
        assertThat(main).containsPattern("<h1 class=\"page-title\">\\s*Ciao di nuovo\\s*</h1>")
                .contains("Accedi per vedere la tua settimana.");
        assertThat(main).doesNotContain("class=\"card\"").doesNotContain("Bentornat");
        assertThat(main.split("<h1", -1).length - 1).isEqualTo(1);
    }

    @Test
    @DisplayName("«Mantieni l'accesso»: l'etichetta è la riga, con il perché, e la casella spenta a destra")
    void keepMeSignedInIsARow() {
        String main = LayoutPages.main(new AuthPages().login(Map.of()));
        int row = main.indexOf("<label class=\"auth-remember\" for=\"remember-me\">");
        assertThat(row).isNotNegative();
        String label = main.substring(row, main.indexOf("</label>", row));
        assertThat(label).contains("Mantieni l&#39;accesso").contains("Resti dentro anche dopo un aggiornamento");
        assertThat(label.indexOf("type=\"checkbox\"")).as("la casella dopo le parole, cioè a destra")
                .isGreaterThan(label.indexOf("Resti dentro"));
        assertThat(OnboardingPages.field(main, "remember-me")).doesNotContain("checked");
    }

    @Test
    @DisplayName("un avviso solo, anche con due parametri; la lingua in uso lo dice")
    void oneNoticeAndTheLanguage() {
        String main = LayoutPages.main(new AuthPages().login(Map.of(), "error", "", "expired", ""));
        assertThat(main.split("class=\"alert ", -1).length - 1).isEqualTo(1);
        assertThat(main).contains("<a href=\"/login?lang=it\" aria-current=\"true\">Italiano</a>")
                .contains("<a href=\"/login?lang=en\">English</a>");
        assertThat(main).contains("<p class=\"auth-other\">").contains("href=\"/register\"");
    }
}
