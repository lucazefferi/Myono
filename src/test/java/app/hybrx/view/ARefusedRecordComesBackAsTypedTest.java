package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.hybrx.model.AthleteRecord;
import app.hybrx.model.RecordArea;

/**
 * Un record si scrive come lo si è scritto, e un rifiuto torna nel suo foglio (taglio 8, D4, e la critica
 * al piano E1, E6, E9).
 *
 * <p><b>E1, già in produzione.</b> Il foglio «+» aveva due campi con lo stesso nome {@code value}, il carico e
 * la distanza; lo script svuotava quello nascosto ma il browser lo mandava lo stesso, e Spring unisce i
 * valori ripetuti con la virgola: un nuoto da 1500 m arrivava «,1500» e si salvava 0,15 m; una panca da
 * 62,5 arrivava «62,5,» e si perdeva. Qui il modulo si prende <b>dalla pagina resa</b> e si manda come lo
 * manda il browser, tutti i campi compreso quello nascosto e vuoto.
 *
 * <p><b>D4.</b> Un record respinto spariva in silenzio: «110 kg» nel carico, o il foglio di un record
 * calcolato salvato con la sola data, tornavano alla carta come salvati (riprodotto il 26/09, R4 e R4b).
 * <b>E6</b>: la correzione, «1.0» nelle ore e 30 minuti, scriveva 0:30:00. <b>E9</b>: i valori di un
 * rifiuto si riaprono sul foglio dello stesso esercizio, non sulla stessa posizione.
 */
class ARefusedRecordComesBackAsTypedTest {

    private static AthleteRecord saved(HistoryPages.Storico storico) {
        ArgumentCaptor<AthleteRecord> row = ArgumentCaptor.forClass(AthleteRecord.class);
        verify(storico.recordRows).save(row.capture());
        return row.getValue();
    }

    @Test
    @DisplayName("il «+» come lo manda il browser: un nuoto da 1500 m si salva 1500 m, non 0,15")
    void aSwimFromThePlusIsFifteenHundredMetres() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        String page = storico.render(storico.get("/storico/record", "aggiungi", "true"));
        HistoryPages.Form form = HistoryPages.Form.around(page, "id=\"rec-dist\"")
                .typing("area", "swim").typing("label", "1500 in vasca")
                .typingInto("rec-dist", "1500");

        BodyPages.Answer sent = storico.post(form);

        assertThat(sent.flash()).doesNotContainKey("recordTyped");
        assertThat(saved(storico).getValue()).isEqualByComparingTo("1500");
    }

    @Test
    @DisplayName("il «+» come lo manda il browser: una panca da 62,5 si salva 62,5, non si perde")
    void aBenchFromThePlusKeepsItsComma() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        String page = storico.render(storico.get("/storico/record", "aggiungi", "true"));
        HistoryPages.Form form = HistoryPages.Form.around(page, "id=\"rec-load\"")
                .typing("area", "gym").typing("label", "Panca piana")
                .typingInto("rec-load", "62,5");

        storico.post(form);

        assertThat(saved(storico).getValue()).isEqualByComparingTo("62.5");
    }

    @Test
    @DisplayName("«110 kg» dal «+»: niente scritto, il foglio d'aggiunta aperto con la frase e «110 kg»")
    void aLoadThatDoesNotReadComesBack() {
        HistoryPages.Storico storico = new HistoryPages.Storico();

        BodyPages.Answer sent = storico.post("/storico/record", "area", "gym", "label", "Panca piana",
                "distance", "1k", "load", "110 kg", "metres", "", "hours", "", "minutes", "", "seconds", "");

        verify(storico.recordRows, never()).save(any());
        assertThat(sent.redirect()).isEqualTo("/storico/record?aggiungi=true#rec-add");
        String sheet = TemplatePages.element(storico.render(storico.follow(sent)), "id=\"rec-add\"");
        assertThat(sheet).contains(" open=\"open\"").contains("Un numero non si legge")
                .contains("value=\"110 kg\"").contains("value=\"Panca piana\"")
                .containsPattern("<option value=\"gym\"[^>]*selected=\"selected\"");
    }

    @Test
    @DisplayName("il foglio di un record calcolato salvato con la sola data: la frase nel foglio di quella riga")
    void aCalculatedRecordSavedWithOnlyADateIsSaid() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        storico.lifted("Panca piana", "62.5", 10);
        String page = storico.render(storico.get("/storico/record", "aperta", "gym", "riga", "0"));
        HistoryPages.Form form = HistoryPages.Form.around(page, "id=\"rec-gym-0-v\"")
                .typingInto("rec-gym-0-v", "").typingInto("rec-gym-0-d", "2026-09-01");

        BodyPages.Answer sent = storico.post(form);

        verify(storico.recordRows, never()).save(any());
        assertThat(sent.redirect()).isEqualTo("/storico/record?aperta=gym&riga=0#rec-gym-0");
        String sheet = TemplatePages.element(storico.render(storico.follow(sent)), "id=\"rec-gym-0\"");
        assertThat(sheet).contains(" open=\"open\"").contains("Scrivi il carico")
                .contains("value=\"2026-09-01\"");
    }

    @Test
    @DisplayName("un rifiuto torna sul foglio dello stesso esercizio anche se le righe si sono spostate (E9)")
    void aRefusalFollowsTheExerciseNotThePosition() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        storico.lifted("Panca piana", "62.5", 10);
        storico.lifted("Squat", "90", 3);
        String page = storico.render(storico.get("/storico/record", "aperta", "gym", "riga", "0"));
        HistoryPages.Form form = HistoryPages.Form.around(page, "id=\"rec-gym-0-v\"").typingInto("rec-gym-0-v", "1025");

        BodyPages.Answer sent = storico.post(form);
        // Fra l'invio e la pagina di dopo, una sincronizzazione rileva un curl da 20 kg: in testa, e la
        // panca scende di una riga.
        storico.lifted("Curl", "20", 1);

        String after = storico.render(storico.follow(sent));
        assertThat(TemplatePages.element(after, "id=\"rec-gym-1\"")).as("la panca, ora seconda")
                .contains(" open=\"open\"").contains("value=\"1025\"").contains("Panca piana");
        assertThat(TemplatePages.element(after, "id=\"rec-gym-0\"")).as("il curl, al posto di prima")
                .doesNotContain(" open=\"open\"").doesNotContain("1025");
    }

    @Test
    @DisplayName("la correzione: «1.0» nelle ore e 30 minuti non scrive 0:30:00 sopra al tempo (E6)")
    void aCorrectionThatDoesNotReadWritesNothing() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        AthleteRecord hyrox = storico.written(RecordArea.HYROX, "Hyrox Milano", "4360");

        BodyPages.Answer sent = storico.post("/storico/record/" + hyrox.getId(), "area", "hyrox",
                "label", "Hyrox Milano", "hours", "1.0", "minutes", "30", "seconds", "", "riga", "0", "p", "0");

        assertThat(hyrox.getValue()).isEqualByComparingTo("4360");
        assertThat(sent.flash()).containsKey("recordTyped");
        String sheet = TemplatePages.element(storico.render(storico.follow(sent)), "id=\"rec-hyrox-0\"");
        assertThat(sheet).contains(" open=\"open\"").contains("value=\"1.0\"").contains("Un numero non si legge");

        storico.post("/storico/record/" + hyrox.getId(), "area", "hyrox", "label", "Hyrox Milano",
                "hours", "1", "minutes", "10", "seconds", "5", "riga", "0");
        assertThat(hyrox.getValue()).as("e una correzione che si legge si scrive").isEqualByComparingTo("4205");
    }

    @Test
    @DisplayName("salvato da pagina 2, si torna a pagina 2 della carta (E5)")
    void aSaveComesBackToItsPage() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        AthleteRecord hyrox = storico.written(RecordArea.HYROX, "Hyrox Milano", "4360");

        BodyPages.Answer sent = storico.post("/storico/record/" + hyrox.getId(), "area", "hyrox",
                "label", "Hyrox Milano", "hours", "1", "minutes", "12", "seconds", "40", "riga", "3", "p", "2");

        assertThat(sent.redirect()).isEqualTo("/storico/record?aperta=hyrox&p=2#rec-card-hyrox");
        assertThat(storico.post("/storico/record/elimina", "recordId", hyrox.getId().toString(),
                "area", "hyrox", "label", "Hyrox Milano", "p", "2").redirect())
                .isEqualTo("/storico/record?aperta=hyrox&p=2#rec-card-hyrox");
    }

    /**
     * <b>La chiave di un rifiuto entra nella sessione tagliata come i valori</b> (verifica del codice del taglio 8,
     * 27/09; la regola di S-201, «la sessione non porta quello che è arrivato»). I valori passavano da
     * {@code forTheFlash}, il nome della riga che fa da chiave no: una richiesta scritta a mano con {@code riga} e
     * un nome da due megabyte li metteva interi nella sessione. Il nome di una riga vera sta nei 120, quindi la
     * chiave trova ancora il suo foglio.
     */
    @Test
    @DisplayName("un rifiuto con un nome enorme: la chiave nel flash tagliata alla misura del nome")
    void theKeyOfARefusalIsCutLikeTheValues() {
        HistoryPages.Storico storico = new HistoryPages.Storico();

        BodyPages.Answer sent = storico.post("/storico/record", "area", "gym", "label", "x".repeat(200_000),
                "load", "110 kg", "riga", "0");

        verify(storico.recordRows, never()).save(any());
        app.hybrx.dto.RecordForm.Refused refused = (app.hybrx.dto.RecordForm.Refused) sent.flash().get("recordTyped");
        assertThat(refused.row()).hasSize(app.hybrx.dto.TextLimits.RECORD_LABEL);
        assertThat(refused.form().label()).hasSize(app.hybrx.dto.TextLimits.RECORD_LABEL);
    }
}
