package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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

    private static final Pattern FORM_TAG = Pattern.compile("<form\\b[^>]*>");

    /**
     * Quanti moduli della pagina resa vanno a questo indirizzo, controllando che ognuno porti {@code data-send-once}.
     */
    private static int everyFormTo(String page, String action) {
        Matcher tag = FORM_TAG.matcher(page);
        int seen = 0;
        while (tag.find()) {
            if (action.equals(HistoryPages.Form.attribute(tag.group(), "action"))) {
                assertThat(tag.group()).as("il modulo che scrive, %s", action).containsPattern("\\sdata-send-once[\\s>=]");
                seen++;
            }
        }
        return seen;
    }

    /**
     * <b>Il «+» dei record, il foglio di un record calcolato e il «+» degli infortuni partono una volta</b>
     * (verifica del codice del taglio 8, 27/09). Scrivono una riga nuova a ogni invio, e il doppio tocco su
     * «Salva» ne scriveva due <b>anche con lo script</b>: {@code [data-sheet-save]} cambia la parola del bottone e
     * di proposito non ferma il secondo invio. Un record doppio, togliendolo, ricompare (DA-FARE §23, D9); un
     * infortunio doppio il coach lo conta due volte, e occupa due dei dieci posti degli aperti.
     */
    @Test
    @DisplayName("i fogli dello storico che scrivono una riga nuova partono una volta")
    void theStoricoSheetsThatWriteARowGoOnce() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        storico.lifted("Panca piana", "62.5", 10);
        storico.written(app.myono.model.RecordArea.SWIM, "1500 in vasca", "1500");
        storico.injury("Soleo", 20, null);

        String records = storico.render(storico.get("/storico/record", "aperta", "gym"));
        assertThat(everyFormTo(records, "/storico/record"))
                .as("il «+» e il foglio della panca, che è calcolata").isGreaterThanOrEqualTo(2);
        String injuries = storico.render(storico.get("/storico/infortuni"));
        assertThat(everyFormTo(injuries, "/storico/infortuni")).as("il «+» degli infortuni").isEqualTo(1);
    }
}
