package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.AthleteEvent;

/**
 * Un risultato o una correzione respinti dallo storico delle gare tornano nel foglio di QUELLA gara, con
 * la frase e quello che si era scritto (taglio 8, D1, e la critica al piano E3 ed E4).
 *
 * <p><b>Prima.</b> Riprodotto il 26/09 ({@code t8/rifiuti.mjs}): un risultato o una correzione rifiutati
 * tornavano su {@code /storico/gare} con aperto il foglio «Fissa una gara o un evento» e dentro «Servono
 * il giorno e il nome…» - la frase del foglio d'aggiunta, su un invio che non ne parlava - e i valori
 * scritti persi. Una gara tolta in un'altra scheda non si distingueva da un modulo incompleto; da
 * «Gare, eventi e obiettivi» non si leggeva niente da nessuna parte. E i valori di un rifiuto, senza la
 * chiave della gara, sarebbero finiti precompilati in tutti i fogli della pagina.
 *
 * <p>Per HTTP, con i controller e i servizi veri ({@link HistoryPages.Storico}): il redirect, il flash, e la
 * pagina che il browser apre subito dopo, resa.
 */
class AStoricoRefusalLandsInItsSheetTest {

    @Test
    @DisplayName("un risultato illeggibile dallo storico: il foglio di quella gara, la frase, i valori scritti; niente scritto")
    void aRefusedResultComesBackToItsRace() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        AthleteEvent verona = storico.race("Mezza di Verona", 35);
        AthleteEvent bergamo = storico.race("Mezza di Bergamo", 70);

        BodyPages.Answer sent = storico.post("/events/" + verona.getId() + "/result",
                "hours", "5.0", "minutes", "47", "seconds", "00", "distanceKm", "21,1",
                "heartRate", "", "elevation", "", "note", "caldo", "from", "storico", "p", "0");

        assertThat(sent.redirect()).as("al foglio di quella gara, alla sua ancora")
                .startsWith("/storico/gare?risultato=" + verona.getId())
                .endsWith("#race-" + verona.getId());
        verify(storico.resultRows, never()).claim(any(), any(), any(), any(), any());

        String page = storico.render(storico.follow(sent));
        String itsSheet = TemplatePages.element(page, "id=\"race-" + verona.getId() + "\"");
        String theOther = TemplatePages.element(page, "id=\"race-" + bergamo.getId() + "\"");
        assertThat(itsSheet).as("aperto dal server").contains(" open=\"open\"")
                .contains("data-arrive-here")
                .as("con la frase del risultato").contains("Un numero non si legge")
                .as("e le ore com'erano scritte").contains("value=\"5.0\"").contains("caldo");
        assertThat(page).as("il foglio d'aggiunta resta chiuso, e la sua frase non c'e'")
                .doesNotContain("Servono il giorno e il nome");
        assertThat(TemplatePages.element(page, "id=\"event-sheet\"")).doesNotContain(" open=\"open\"");
        assertThat(theOther).as("l'altra gara non si apre, e non si prende i numeri scritti per questa (E3)")
                .doesNotContain(" open=\"open\"")
                .doesNotContain("Un numero non si legge")
                .doesNotContain("value=\"5.0\"")
                .doesNotContain("caldo");
    }

    /**
     * <b>Una gara passata non si corregge</b> (04/11, Luca: <i>«Si deve poter modificare solo cose di oggi e future non
     * cose passate (tranne i risultati delle gare e degli allenamenti e test)»</i>). Fino ad allora il foglio di una gara
     * dello storico aveva sotto al risultato la piega «Modifica», con il giorno, il nome e lo sport: si spostava una gara
     * corsa un mese fa, o la si rinominava. Ora la correzione torna al foglio con la frase, e la gara resta com'era; e nel
     * foglio i campi della data non ci sono più.
     */
    @Test
    @DisplayName("una correzione di una gara passata, dallo storico: rifiutata con la frase, e la gara com'era")
    void aRefusedCorrectionComesBackToItsRace() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        AthleteEvent verona = storico.race("Mezza di Verona", 35);

        BodyPages.Answer sent = storico.post("/events/" + verona.getId(),
                "eventOn", HistoryPages.TODAY.minusDays(30).toString(), "kind", "RACE", "sport", "RUNNING",
                "title", "Mezza di Vicenza", "from", "storico", "p", "0");

        assertThat(sent.redirect()).startsWith("/storico/gare?risultato=" + verona.getId());
        String page = storico.render(storico.follow(sent));
        String itsSheet = TemplatePages.element(page, "id=\"race-" + verona.getId() + "\"");
        assertThat(itsSheet).contains(" open=\"open\"").contains("Una data già passata non si corregge")
                .as("nel foglio solo com'è andata: niente giorno, niente nome")
                .doesNotContainPattern("name=\"(eventOn|title|kind)\"");
        assertThat(TemplatePages.element(page, "id=\"event-sheet\"")).doesNotContain(" open=\"open\"");
        assertThat(verona.getTitle()).isEqualTo("Mezza di Verona");
        assertThat(verona.getEventOn()).isEqualTo(HistoryPages.TODAY.minusDays(35));
    }

    @Test
    @DisplayName("una gara che non c'e' piu': la frase sotto la testata, sullo storico e su «Gare, eventi e obiettivi»")
    void aRaceThatIsGoneIsSaid() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        storico.race("Mezza di Verona", 35);
        String gone = java.util.UUID.randomUUID().toString();

        BodyPages.Answer fromTheHistory = storico.post("/events/" + gone + "/result",
                "hours", "1", "minutes", "47", "from", "storico");
        assertThat(fromTheHistory.flash()).containsEntry("raceGone", Boolean.TRUE);
        assertThat(fromTheHistory.redirect()).isEqualTo("/storico/gare");
        String page = storico.render(storico.follow(fromTheHistory));
        assertThat(page).contains("Questa gara non c’è più")
                .doesNotContain("Servono il giorno e il nome")
                .doesNotContain(" open=\"open\"");

        BodyPages.Answer fromTheProgramme = storico.post("/events/" + gone + "/result",
                "hours", "1", "minutes", "47", "from", "programma");
        assertThat(fromTheProgramme.flash()).containsEntry("raceGone", Boolean.TRUE)
                .doesNotContainKey("eventError");
        assertThat(fromTheProgramme.redirect()).isEqualTo("/programma#gare");

        BodyPages.Answer correction = storico.post("/events/" + gone,
                "eventOn", "2026-08-22", "kind", "RACE", "sport", "RUNNING", "title", "Mezza", "from", "storico");
        assertThat(correction.flash()).as("anche una correzione su una gara tolta")
                .containsEntry("raceGone", Boolean.TRUE).doesNotContainKey("raceError");
    }

    /**
     * <b>Il risultato salvato dalla seconda pagina torna alla seconda pagina</b> (critica al piano, E5): il
     * modulo non mandava il numero di pagina, e si tornava alla prima, dove la riga appena scritta non c'e'.
     * Il modulo si legge dalla pagina resa e si manda cosi' com'e': i due lati, il campo e chi lo legge.
     */
    @Test
    @DisplayName("un risultato salvato dalla seconda pagina torna alla seconda pagina, non in cima (E5)")
    void aResultSavedOnPageTwoStaysOnPageTwo() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        AthleteEvent last = null;
        for (int day = 1; day <= app.myono.service.HistoryAndRecordsService.A_PAGE + 3; day++) {
            last = storico.race("Gara " + day, day);
        }
        String page = storico.render(storico.get("/storico/gare", "p", "1", "risultato", last.getId().toString()));

        // Dal 26/10 il foglio ha un modulo solo, verso la correzione della gara, che porta anche il risultato.
        HistoryPages.Form form = HistoryPages.Form.around(page, "action=\"/events/" + last.getId() + "\"")
                .typing("hours", "1").typing("minutes", "47").typing("seconds", "0");
        BodyPages.Answer saved = storico.post(form);

        assertThat(saved.redirect()).isEqualTo("/storico/gare?p=1#elenco");
        // Il foglio manda solo il risultato (04/11): la data è passata, e il risultato si scrive lo stesso.
        verify(storico.resultRows).claim(any(), any(), any(), any(), any());
    }

    /**
     * <b>«Togli» dentro al foglio di una gara, dalla seconda pagina, torna alla seconda pagina</b> (verifica col
     * dito del taglio 8, 27/09; la regola E5, <i>«quando elimino qualcosa non deve riportarmi in cima»</i>). La X
     * della riga il numero di pagina lo portava, il modulo della piega «Modifica» no: si tornava alla prima, e
     * la gara che restava sulla seconda non si vedeva. Il modulo si prende dal foglio reso e si manda com'è.
     */
    @Test
    @DisplayName("«Togli» nel foglio di una gara della seconda pagina torna alla seconda pagina (E5)")
    void aRaceDroppedFromItsSheetOnPageTwoStaysOnPageTwo() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        AthleteEvent last = null;
        for (int day = 1; day <= app.myono.service.HistoryAndRecordsService.A_PAGE + 3; day++) {
            last = storico.race("Gara " + day, day);
        }
        String page = storico.render(storico.get("/storico/gare", "p", "1", "risultato", last.getId().toString()));
        String sheet = TemplatePages.element(page, "id=\"race-" + last.getId() + "\"");

        HistoryPages.Form drop = HistoryPages.Form.around(sheet, "class=\"event-drop\"");
        assertThat(drop.action()).isEqualTo("/events/" + last.getId() + "/delete");
        BodyPages.Answer dropped = storico.post(drop);

        assertThat(dropped.redirect()).isEqualTo("/storico/gare?p=1#elenco");
    }

    @Test
    @DisplayName("sulla pagina del programma la frase della gara tolta si legge nella carta delle gare")
    void theProgrammePageSaysItToo() {
        String page = TheProgrammePageRendersTest.renderWith(Map.of("raceGone", Boolean.TRUE));
        assertThat(TemplatePages.element(page, "id=\"gare\""))
                .contains("Questa gara non c’è più");
    }
}
