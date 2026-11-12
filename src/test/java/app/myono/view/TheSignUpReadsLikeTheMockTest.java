package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La registrazione, il mock 51 (taglio 10, 27/09), resa dal controller vero da anonimi ({@link AuthPages}).
 *
 * <p><b>Prima</b> che l'account nasce in attesa e lo si attiva a mano lo si scopriva dopo l'invio - «perché mi
 * registro ma non entro?», la domanda del primo contatto (README). Ora la beta chiusa si dice prima dei campi
 * (T10-D16). Le password stanno una sotto l'altra: il mock le affianca, e a 360 «CONFERMA PASSWORD» in mezza riga
 * va a capo. I documenti si leggono da due collegamenti fuori dall'etichetta del consenso: dentro, toccarli
 * spunterebbe la casella. Niente tessera intorno al modulo (T10-D10).
 */
class TheSignUpReadsLikeTheMockTest {

    @Test
    @DisplayName("la beta chiusa detta prima dei campi, il titolo del mock, nessuna tessera")
    void theClosedBetaComesFirst() {
        String main = LayoutPages.main(new AuthPages().register(Map.of()));
        int beta = main.indexOf("<div class=\"auth-beta\">");
        assertThat(beta).isNotNegative().isLessThan(main.indexOf("<form"));
        assertThat(main.substring(beta)).contains("Siamo in beta chiusa.").contains("Attiviamo gli account a mano");
        assertThat(main).containsPattern("<h1 class=\"page-title\">\\s*Crea il tuo account\\s*</h1>")
                .doesNotContain("class=\"card\"");
    }

    @Test
    @DisplayName("le password una sotto l'altra, i documenti fuori dalle etichette, tutti i colori")
    void theFieldsAreTheMocksWhereTheyFit() {
        String main = LayoutPages.main(new AuthPages().register(Map.of()));
        String form = main.substring(main.indexOf("<form"), main.indexOf("</form>"));
        // Una sotto l'altra: nessun contenitore a due colonne fra le due.
        String between = form.substring(form.indexOf("id=\"password\""), form.indexOf("id=\"confirmPassword\""));
        assertThat(between).doesNotContain("<div");
        // I collegamenti ai documenti non stanno dentro a nessuna etichetta.
        for (String doc : new String[] {"href=\"/privacy-policy\"", "href=\"/terms\""}) {
            int at = form.indexOf(doc);
            assertThat(at).isNotNegative();
            assertThat(form.lastIndexOf("<label", at)).as("%s fuori dall'etichetta", doc)
                    .isLessThan(form.lastIndexOf("</label>", at));
            assertThat(form.substring(form.lastIndexOf("<", at), at)).contains("<a ");
        }
        assertThat(form.split("class=\"swatch ", -1).length - 1).as("tutti i colori")
                .isEqualTo(app.myono.model.Accent.values().length);
        assertThat(form).contains("class=\"btn btn-primary auth-go\"");
        assertThat(main.substring(main.indexOf("</form>"))).contains("<p class=\"auth-other\">")
                .contains("href=\"/login\"");
    }
}
