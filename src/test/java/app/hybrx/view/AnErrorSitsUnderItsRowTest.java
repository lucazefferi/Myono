package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Un errore di validazione sta sotto alla riga, e un modulo fermato non dice che sta salvando.
 *
 * <p><b>Riportato così</b>, con due fotografie del foglio di un record di corsa: <i>«l'errore non deve
 * far collassare la input, mettili sotto»</i>. Tre caselle h/m/s in una riga flex; il messaggio
 * «Il valore deve essere inferiore o uguale a 59» veniva inserito <em>dentro</em> alla riga, dopo la
 * casella, e diventava una colonna in più: le caselle si stringevano a fessure, e con il messaggio
 * delle ore sparivano del tutto. Sotto, lo stesso foglio diceva «Salvataggio… ✓» per una richiesta
 * che la validazione aveva appena fermato.
 *
 * <p>Il comportamento è stato misurato nel browser, con il markup del foglio e i file veri: prima
 * della correzione caselle da 38 px, due messaggi dentro alla riga e il bottone in «Salvataggio…»;
 * dopo, caselle da 77 px, messaggi sotto alla riga e il bottone fermo. Qui restano i fatti sul
 * sorgente che reggono quella misura — che si esce dalla riga, e che chi reagisce a un invio chiede
 * prima se verrà fermato.
 */
class AnErrorSitsUnderItsRowTest {

    private static final Path JS = Path.of("src/main/resources/static/js/app.js");

    @Test
    @DisplayName("il messaggio esce da ogni riga di controlli affiancati prima di inserirsi")
    void theMessageLeavesTheRow() throws IOException {
        String js = senzaCommenti(Files.readString(JS, StandardCharsets.UTF_8));
        int show = js.indexOf("function show(field, message)");
        assertThat(show).as("il messaggio si mostra in un posto solo").isPositive();
        String corpo = js.substring(show, js.indexOf("\n  }\n", show));

        assertThat(corpo)
                .as("sale finche' il contenitore dispone i figli in orizzontale, ma non oltre il modulo")
                .contains("anchor.parentNode !== field.form && sideBySide(anchor.parentNode)");
        assertThat(js)
                .as("orizzontale vuol dire flex in riga o griglia a piu' colonne, letto dallo stile calcolato")
                .contains("function sideBySide(element)")
                .contains("style.flexDirection.indexOf('row') === 0")
                .contains("style.gridTemplateColumns");
    }

    @Test
    @DisplayName("chi dice «Salvataggio…» chiede prima se l'invio verra' fermato")
    void aRefusedFormIsNotSaving() throws IOException {
        String js = senzaCommenti(Files.readString(JS, StandardCharsets.UTF_8));

        assertThat(js)
                .as("una domanda sola, che rispetta formnovalidate come il browser")
                .contains("window.hybrxRefuses = function (form, submitter)")
                .contains("!(submitter && submitter.formNoValidate)");

        // Ogni punto che accende is-saving, e la rotella di data-waiting, viene dopo la domanda.
        // (Il salva del foglio della scheda, «save.classList.add», se n'e' andato con il foglio il 05/10.)
        for (String acceso : new String[] {
                "salva.classList.add('is-saving')",
                "waiting.hidden = false"}) {
            int dove = js.indexOf(acceso);
            assertThat(dove).as(acceso + " c'e'").isPositive();
            int ascoltatore = js.lastIndexOf("addEventListener('submit'", dove);
            assertThat(js.substring(ascoltatore, dove))
                    .as(acceso + ": un modulo che la validazione ferma non sta salvando niente")
                    .contains("hybrxRefuses(form, ");
        }
    }

    private static String senzaCommenti(String js) {
        return js.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)^\\s*//.*$", "");
    }
}
