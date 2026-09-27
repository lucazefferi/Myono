package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * «Account eliminato» resta sulla pagina (taglio 10, critica della pagina E9, 27/09).
 *
 * <p><b>Prima</b> {@code /login?deleted} lo disegnava {@code .alert-success}, l'avviso a comparsa che sfuma dopo
 * quattro secondi: misurato sul banco, opacità 1 a 0,6 s e 0 a 5 s. La conferma dell'azione più irreversibile
 * dell'applicazione spariva mentre la si leggeva - la casa l'aveva già detto per la registrazione.
 */
class TheDeletedAccountNoticeStaysTest {

    @Test
    @DisplayName("la conferma dell'account eliminato è un avviso fermo, non quello che sfuma")
    void theDeletionNoticeDoesNotFade() {
        String main = LayoutPages.main(new AuthPages().login(Map.of(), "deleted", ""));
        int at = main.indexOf("Il tuo account e tutti i dati sono stati eliminati");
        assertThat(at).isNotNegative();
        // La frase sta in uno span dentro all'avviso (con il sospeso ci sono due frasi): conta il riquadro.
        int box = main.lastIndexOf("<div class=\"alert", at);
        String tag = main.substring(box, main.indexOf('>', box) + 1);
        assertThat(tag).doesNotContain("alert-success").contains("alert-notice");
    }
}
