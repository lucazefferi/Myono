package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Le pagine d'errore si leggono come la schermata 30 del mock (taglio 9, 27/09).
 *
 * <p><b>Prima</b>: una carta con il marchio grande, «Non trovato», «Questa pagina o risorsa non esiste.» e un
 * bottone grigio «Torna alla dashboard» - la pagina si chiama Home ovunque, e il bottone grigio accanto a
 * niente non diceva quale fosse la strada. <b>Ora</b>: il numero sbiadito (404 e 403; il 500 senza), il segno,
 * una frase con le parole di chi guarda, «Torna alla home» pieno, e con l'accesso «Oppure apri il menu», una
 * label per la casella del cassetto che funziona senza script. Senza l'accesso il marchio resta, e il menu no:
 * non c'è un cassetto da aprire.
 */
class TheErrorPagesReadLikeTheMockTest {

    private static String page(String view, boolean signedIn) {
        Map<String, Object> model = new HashMap<>();
        return LayoutPages.main(LayoutPages.render(view, model, signedIn));
    }

    @Test
    @DisplayName("il 404 con l'accesso: il numero, la frase, la home, il menu")
    void theNotFound() {
        String main = page("error/404", true);

        assertThat(main).contains("class=\"error-page-number\"").contains(">404<")
                .containsPattern("<h1[^>]*>Qui non c&#39;è niente</h1>")
                .contains("Questa pagina non esiste, o è stata spostata.")
                .containsPattern("class=\"btn btn-primary error-page-home\"[^>]*href=\"/dashboard\"|href=\"/dashboard\"[^>]*class=\"btn btn-primary error-page-home\"")
                .contains("Torna alla home")
                .containsPattern("<label class=\"error-page-menu\" for=\"menu-toggle\">Oppure apri il menu</label>")
                .doesNotContain("class=\"brand\"");
    }

    @Test
    @DisplayName("il 403 dice di chi è la pagina; il 500 non dice il numero")
    void theOtherTwo() {
        assertThat(page("error/403", true)).contains(">403<").contains("Questa pagina non è tua");
        String broken = page("error/500", true);
        assertThat(broken).doesNotContain("error-page-number").contains("Qualcosa è andato storto")
                .contains("error-page-sign is-alone");
    }

    /** Scan S-241: lo spool pieno e il limite del container dicono cosa fare, non «non trovato». */
    @Test
    @DisplayName("il 413 dice delle foto e cosa fare, senza il numero")
    void theUploadTooLarge() {
        String main = page("error/413", true);

        assertThat(main).doesNotContain("error-page-number").contains("Foto troppo grandi")
                .contains("Riprova con meno foto").contains("Torna alla home");
    }

    /**
     * 14/11: il server occupato - il posto della password (BoundedPasswordEncoder) o lo spool dei caricamenti (UploadGate) -
     * dice di riprovare fra poco, senza il numero. Una pagina sola per le due strade.
     */
    @Test
    @DisplayName("il 503 dice di riprovare fra poco, senza il numero")
    void theUploadBusy() {
        String main = page("error/503", true);

        assertThat(main).doesNotContain("error-page-number").contains("Un momento")
                .contains("Riprova tra qualche secondo").contains("Torna alla home");
    }

    @Test
    @DisplayName("senza l'accesso: il marchio, il titolo come h2, e nessun menu da aprire")
    void anonymous() {
        String main = page("error/404", false);

        assertThat(main).contains("class=\"brand\"").containsPattern("<h2[^>]*>Qui non c&#39;è niente</h2>")
                .doesNotContain("menu-toggle").contains("Torna alla home");
    }
}
