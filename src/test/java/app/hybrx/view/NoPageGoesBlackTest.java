package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Fra due pagine niente nero</b> (Luca, 08/11: <i>«deve essere tutto immediato e fluido senza scatto o schermate nere»</i>).
 *
 * <p>Ogni collegamento fuori da Home, Calendario e Chat, e ogni modulo che finisce su una pagina, la carica intera; fra le due
 * il telefono mostrava il fondo nero della vista. La transizione fra documenti tiene la pagina di prima finché la nuova è
 * pronta, con le due barre ferme. Che il browser la faccia si è visto in Chromium (l'evento {@code pagereveal} con la sua
 * transizione, su un collegamento e su un modulo; senza la regola, niente); questa prova tiene la regola nel foglio, fuori
 * dai commenti, perché toglierla non rompe niente che si veda nel codice.
 */
class NoPageGoesBlackTest {

    private static String css() throws Exception {
        String text = Files.readString(Path.of("src/main/resources/static/css/app.css"));
        return text.replaceAll("(?s)/\\*.*?\\*/", "");
    }

    @Test
    @DisplayName("ogni pagina accetta la transizione fra documenti, e le due barre restano ferme")
    void everyPageOptsIn() throws Exception {
        String css = css();
        assertThat(css).containsPattern("@view-transition\\s*\\{\\s*navigation:\\s*auto;\\s*\\}");
        assertThat(css).containsPattern("nav\\.top\\s*\\{\\s*view-transition-name:\\s*hybrx-top;");
        assertThat(css).containsPattern("\\.bottom-bar\\s*\\{\\s*view-transition-name:\\s*hybrx-bar;");
    }
}
