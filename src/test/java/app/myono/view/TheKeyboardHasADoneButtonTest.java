package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Sopra la tastiera dei numeri c'è «Fatto», che la chiude</b> (03/12, con la cattura della seduta e la tastiera numerica
 * dell'iPhone, in basso a destra un riquadro disegnato: <i>«Aggiungi un bottone qua per approvare/inserire che chiude la
 * tastiera»</i>). Nell'app la tastiera numerica non ha un tasto per chiudersi, e nemmeno la barra con la spunta di Safari.
 *
 * <p>Il bottone sta una volta sola nel guscio, nascosto; lo script lo scopre mentre il fuoco è in un campo di numeri (gli
 * stessi campi che si selezionano al tocco), solo con il dito e fuori dai fogli (che hanno il loro «Salva»), e toccato toglie
 * il fuoco al campo: la tastiera si chiude e il campo si salva come all'uscita. Fatti del sorgente: come si vede lo dicono le catture.
 */
class TheKeyboardHasADoneButtonTest {

    private static String read(String path) throws IOException {
        return Files.readString(Path.of(path), StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    @Test
    @DisplayName("il bottone nel guscio, fisso in basso a destra, e lo script che lo accende sui campi di numeri e toglie il fuoco")
    void theDoneButtonIsWired() throws IOException {
        String layout = read("src/main/resources/templates/layout.html");
        assertThat(layout).contains("data-keyboard-done hidden").contains("#{keyboard.done}");
        String css = read("src/main/resources/static/css/app.css");
        String rule = css.substring(css.indexOf("\n.keyboard-done {"));
        rule = rule.substring(0, rule.indexOf("\n}"));
        assertThat(rule).contains("position: fixed;").contains("right: 16px;").contains("bottom: 16px;");
        String js = read("src/main/resources/static/js/app.js");
        String module = js.substring(js.indexOf(" * «Fatto» sopra la tastiera dei numeri"));
        module = module.substring(0, module.indexOf("})();"));
        assertThat(module).contains("matchMedia('(pointer: coarse)')")
                .contains("input[inputmode=\"decimal\"], input[inputmode=\"numeric\"], input[type=\"number\"], input.session-box")
                .contains("closest('[data-keyboard-done]')").contains("event.preventDefault();").contains(".blur();")
                .as("in un foglio aperto no: c'è il suo «Salva»").contains("!!field.closest('dialog[open]')");
    }
}
