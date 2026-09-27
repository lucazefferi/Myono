package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>{@code data-send-once}: un modulo che paga parte una volta, e «Indietro» lo rimette a riposo</b> (verifica
 * delle prove del taglio 7, V20 e V13, 27/09).
 *
 * <p>È la difesa contro la seconda lettura pagata di «Leggi la foto» e contro la seconda nota di «Ricorda
 * questo». La prova guardava solo che il modulo portasse l'attributo ({@code TheNotesAreRowsTest.theSheetsGoOnce}):
 * uno script che non segnava mai il modulo - il secondo tocco partiva - e un {@code pageshow} che non toglieva più
 * il segno - il salva fermo per sempre dopo «Indietro» - restavano verdi. Qui l'ordine e le condizioni, sul codice
 * senza commenti ({@link ScriptSource}); il comportamento l'ha visto il dito sul banco.
 */
class AFormSentOnceStaysOnceTest {

    @Test
    @DisplayName("il primo invio che parte segna il modulo, e quelli dopo si fermano")
    void theFirstSubmitMarksTheForm() throws IOException {
        String code = ScriptSource.code(ScriptSource.APP);
        String submit = ScriptSource.handler(code, "submit", "data-send-once");
        assertThat(submit).as("il gestore dei moduli da mandare una volta").isNotEmpty();

        int only = ScriptSource.at(submit, "!form\\.hasAttribute\\('data-send-once'\\)\\)\\s*\\{\\s*return;");
        int refused = ScriptSource.at(submit, "if\\s*\\(window\\.hybrxRefuses\\(form, event\\.submitter\\)\\)\\s*\\{\\s*return;");
        int stop = ScriptSource.at(submit, "if\\s*\\(form\\.dataset\\.sent === '1'\\)\\s*\\{\\s*event\\.preventDefault\\(\\);\\s*return;");
        int mark = submit.indexOf("form.dataset.sent = '1';");
        assertThat(only).as("solo i moduli che lo chiedono").isPositive();
        assertThat(refused).as("un invio che la validazione ferma non conta").isGreaterThan(only);
        assertThat(stop).as("il secondo si ferma").isGreaterThan(refused);
        assertThat(mark).as("e il primo segna il modulo").isGreaterThan(stop);
    }

    @Test
    @DisplayName("«Indietro» toglie il segno da ogni modulo che lo porta")
    void backClearsTheMark() throws IOException {
        String code = ScriptSource.code(ScriptSource.APP);
        String back = ScriptSource.handler(code, "pageshow", "data-send-once");
        assertThat(back).as("il pageshow dei moduli").isNotEmpty();
        int persisted = ScriptSource.at(back, "if\\s*\\(!event\\.persisted\\)\\s*\\{\\s*return;");
        int each = back.indexOf("document.querySelectorAll('form[data-send-once]').forEach(");
        assertThat(persisted).isPositive();
        assertThat(each).isGreaterThan(persisted);
        assertThat(ScriptSource.block(back, back.indexOf('{', each)))
                .as("e per ognuno il segno si toglie").contains("delete form.dataset.sent;");
    }
}
