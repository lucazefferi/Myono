package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.BodyArea;
import app.myono.repository.PainReportRepository.PainReport;

/**
 * <b>I dolori aperti stanno nella pagina «Dolori e infortuni», separati dagli infortuni veri</b> (Luca, 06/10: «salvare
 * a db i dolori nella stessa sezione infortuni [...] categorizzarli come dolore lieve medio alto tenendoli separati da
 * vero infortunio», e «dai la possibilità di cancellare dolori allo user»). Dal più forte: la zona, la fascia, il numero,
 * la X; nel foglio la barra del numero di adesso, e da 3 in su «Segnalo fra gli infortuni». E lo stesso giorno: Myono
 * che parla in prima persona in cima, ogni sezione con il suo «+», e un dolore che si aggiunge a mano.
 */
class ThePainsAreOnTheInjuriesPageTest {

    private static PainReport pain(BodyArea area, BodyArea.Side side, int intensity, int startedDaysAgo,
            int ratedDaysAgo) {
        return new PainReport(area, side, intensity, HistoryPages.TODAY.minusDays(startedDaysAgo),
                HistoryPages.TODAY.minusDays(ratedDaysAgo).atTime(20, 0).atZone(HistoryPages.NOW.zone()).toInstant());
    }

    private static HistoryPages.Storico withPains() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        when(storico.painRows.openFor(HistoryPages.ATHLETE)).thenReturn(List.of(
                pain(BodyArea.LOWER_BACK, BodyArea.Side.NONE, 2, 5, 5),
                pain(BodyArea.KNEE, BodyArea.Side.RIGHT, 5, 3, 1)));
        storico.injury("Tendinite achillea destra", 13, null);
        return storico;
    }

    @Test
    @DisplayName("una lista sola: i dolori dal più forte, poi gli infortuni, ognuno con la sua etichetta")
    void thePainsComeFirstFromTheStrongest() {
        HistoryPages.Storico storico = withPains();

        String page = storico.render(storico.get("/storico/infortuni"));

        // Luca, 26/10: «Unirei dolori e infortuni, e li riconoscerei con un tag», dai mock la A.
        assertThat(page).contains(">Dolori e infortuni</h1>").doesNotContain(">Dolori</h2>").doesNotContain(">Infortuni</h2>");
        String list = TemplatePages.element(page, "class=\"card history-rows\"");
        int knee = list.indexOf(">Ginocchio, lato destro<");
        int back = list.indexOf(">Zona lombare<");
        int tendon = list.indexOf("Tendinite achillea destra");
        assertThat(knee).isPositive().isLessThan(back);
        assertThat(back).as("nella stessa lista, sopra gli infortuni").isLessThan(tendon);
        String kneeRow = page.substring(page.lastIndexOf("<li", page.indexOf(">Ginocchio, lato destro<")),
                page.indexOf("<dialog", page.indexOf(">Ginocchio, lato destro<")));
        assertThat(kneeRow).contains("class=\"injury-tag is-pain\">Dolore<").as("«medio» lo dice il 5 su 10")
                .doesNotContain(">medio<").contains("pain-moderate").contains(">5<small>su 10</small>")
                .contains("action=\"/storico/dolori/delete\"").contains("name=\"area\" value=\"KNEE\"")
                .contains("name=\"side\" value=\"RIGHT\"")
                .contains("data-confirm=\"Vuoi togliere “Ginocchio, lato destro” dai dolori?\"");
        assertThat(list.substring(back, tendon)).contains("pain-mild");
        String tendonRow = list.substring(list.lastIndexOf("<li", tendon), list.indexOf("</a>", tendon));
        assertThat(tendonRow).contains("class=\"injury-tag is-injury\">Infortunio<")
                .as("«ancora aperto» lo dice «da 13 …»").doesNotContain("ancora aperto");
    }

    @Test
    @DisplayName("il foglio: la barra con il 5 di prima segnato, «È passato», e «Segnalo» solo da 3 in su")
    void theSheetHasTheBarAndTheInjuryFromThree() {
        HistoryPages.Storico storico = withPains();

        String page = storico.render(storico.get("/storico/infortuni"));
        String knee = TemplatePages.element(page, "id=\"pain-knee-right\"");
        String back = TemplatePages.element(page, "id=\"pain-lower_back-none\"");

        assertThat(knee).contains("action=\"/chat/pain\"").contains("class=\"pain-step pain-step-10\"")
                .containsPattern("value=\"5\"[^>]*aria-current=\"true\"").contains("value=\"0\"")
                .contains("action=\"/chat/pain/injury\"").contains("Segnalo fra gli infortuni")
                .as("nel colore dell'accento, come sulla home").contains("btn btn-primary btn-small pain-sheet-wide");
        assertThat(back).contains("action=\"/chat/pain\"").doesNotContain("/chat/pain/injury");
    }

    /**
     * Ogni sezione ha il suo «+» (Luca, 06/10: «sistema layout»): «Aggiungi un infortunio» stava sotto la testata, sopra
     * i dolori, e si leggeva come il comando dei dolori. Le due sezioni ci sono anche senza dolori: «Aggiungi un dolore»
     * ha bisogno della sua. In cima Myono dice, in prima persona, che li segna lui.
     */
    @Test
    @DisplayName("Myono in cima, poi un comando solo, che apre dal basso «Cosa vuoi segnare?» con le due strade")
    void oneCommandOpensTheChoice() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        storico.injury("Tendinite achillea destra", 13, null);

        String page = storico.render(storico.get("/storico/infortuni"));

        int says = page.indexOf("class=\"card myono-says\"");
        int add = page.indexOf(">Aggiungi dolore o infortunio<");
        assertThat(says).isPositive().isLessThan(add);
        assertThat(add).isLessThan(page.indexOf("Tendinite achillea destra"));
        assertThat(page.substring(says, add)).contains("ico-magic")
                .contains("Lo sai? Se in chat mi parli di un dolore o di un infortunio, li segno io qui");
        assertThat(page).doesNotContain(">Aggiungi un dolore</span>\n            </a>").contains("data-sheet-open=\"hurt-add\"")
                .contains("href=\"/storico/infortuni?scegli=true#hurt-add\"");
        String choice = TemplatePages.element(page, "id=\"hurt-add\"");
        assertThat(choice).contains(">Cosa vuoi segnare?<")
                .contains("data-sheet-open=\"pain-add\" data-sheet-replaces").contains(">Un dolore<")
                .contains("data-sheet-open=\"inj-add\" data-sheet-replaces").contains(">Un infortunio<")
                .as("senza script le due strade sono collegamenti ai fogli che il server manda aperti")
                .contains("href=\"/storico/infortuni?nuovo-dolore=true#pain-add\"")
                .contains("href=\"/storico/infortuni?aggiungi=true#inj-add\"");
        assertThat(TemplatePages.element(storico.render(storico.get("/storico/infortuni", "scegli", "true")),
                "id=\"hurt-add\"")).as("?scegli lo manda aperto").contains("open=\"open\"");
    }

    /**
     * «Aggiungi un dolore» (Luca, 06/10: «fai possibilità di inserire anche dolore»): dove, il lato con «Nessun lato»
     * per primo, e la barra senza «È passato», verso /chat/pain/new. Senza script ?nuovo-dolore lo manda aperto.
     */
    @Test
    @DisplayName("il foglio del dolore nuovo: la zona obbligatoria, il lato, dieci gradini verso /chat/pain/new, niente «È passato»")
    void aPainIsAddedFromThePage() {
        HistoryPages.Storico storico = new HistoryPages.Storico();

        String page = storico.render(storico.get("/storico/infortuni", "nuovo-dolore", "true"));

        String sheet = page.substring(page.indexOf("<dialog class=\"checkin-dialog\" id=\"pain-add\""),
                page.indexOf("</dialog>", page.indexOf("id=\"pain-add\"")));
        assertThat(sheet).contains("open=\"open\"").contains("action=\"/chat/pain/new\"")
                .contains("<select id=\"pain-add-area\" name=\"area\" required>").contains(">Scegli la zona<")
                .contains("value=\"KNEE\">Ginocchio<").contains("value=\"LOWER_BACK\">Zona lombare<");
        assertThat(sheet.split("<option ", -1)).as("17 zone e la scelta vuota, poi 4 lati").hasSize(1 + 18 + 4);
        assertThat(sheet.indexOf("value=\"NONE\">Nessun lato<")).isLessThan(sheet.indexOf("value=\"LEFT\">Sinistro<"));
        assertThat(sheet.split("name=\"decision\"", -1)).as("dieci gradini").hasSize(11);
        assertThat(sheet).doesNotContain("value=\"0\"").doesNotContain("pain-gone");

        assertThat(storico.render(storico.get("/storico/infortuni"))).as("senza ?nuovo-dolore il foglio è chiuso")
                .doesNotContainPattern("id=\"pain-add\"[^>]*open=");
    }

    @Test
    @DisplayName("il numero del dolore nuovo va in chat; lo 0, una zona o un numero scritti a mano tornano alla pagina")
    void theNewPainGoesToTheChat() {
        CoachPages.Chat chat = new CoachPages.Chat();
        when(chat.chat.newPainFromPage(any(), any(), any(), org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn(app.myono.dto.ChatReply.answered(java.util.UUID.randomUUID()));

        assertThat(chat.post("/chat/pain/new", "area", "KNEE", "side", "RIGHT", "decision", "6").redirect())
                .isEqualTo("/chat#chat-ultimo");
        verify(chat.chat).newPainFromPage(any(), org.mockito.ArgumentMatchers.eq(BodyArea.KNEE),
                org.mockito.ArgumentMatchers.eq(BodyArea.Side.RIGHT), org.mockito.ArgumentMatchers.eq(6));

        CoachPages.Chat other = new CoachPages.Chat();
        assertThat(other.post("/chat/pain/new", "area", "KNEE", "side", "NONE", "decision", "0").redirect())
                .isEqualTo("/storico/infortuni");
        assertThat(other.post("/chat/pain/new", "area", "", "side", "NONE", "decision", "6").redirect())
                .isEqualTo("/storico/infortuni");
        assertThat(other.post("/chat/pain/new", "area", "SPLEEN", "side", "NONE", "decision", "6").redirect())
                .isEqualTo("/storico/infortuni");
        assertThat(other.post("/chat/pain/new", "area", "KNEE", "side", "NONE", "decision", "11").redirect())
                .isEqualTo("/storico/infortuni");
        verify(other.chat, never()).newPainFromPage(any(), any(), any(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    @DisplayName("senza script ?dolore=KNEE-RIGHT apre il foglio di quel dolore")
    void aSheetOpensWithoutAScript() {
        HistoryPages.Storico storico = withPains();

        String page = storico.render(storico.get("/storico/infortuni", "dolore", "KNEE-RIGHT"));

        assertThat(TemplatePages.element(page, "id=\"pain-knee-right\"")).contains("open=\"open\"");
        assertThat(TemplatePages.element(page, "id=\"pain-lower_back-none\"")).doesNotContain("open=\"open\"");
    }

    @Test
    @DisplayName("la X toglie il dolore dell'atleta; una zona scritta a mano non toglie niente")
    void theXForgetsThePain() {
        HistoryPages.Storico storico = withPains();

        BodyPages.Answer gone = storico.post("/storico/dolori/delete", "area", "KNEE", "side", "RIGHT");
        BodyPages.Answer forged = storico.post("/storico/dolori/delete", "area", "KNEE; DROP", "side", "RIGHT");

        assertThat(gone.redirect()).isEqualTo("/storico/infortuni#dolori");
        assertThat(forged.redirect()).isEqualTo("/storico/infortuni#dolori");
        // Dal 03/11 la X passa dalla strada che rimette le sedute (CoachOperations.forgetPain), non dal solo repository.
        verify(storico.chat).forgetPain(HistoryPages.ATHLETE, BodyArea.KNEE, BodyArea.Side.RIGHT);
        verify(storico.chat, org.mockito.Mockito.times(1)).forgetPain(any(), any(), any());
        assertThat(gone.flash()).as("niente è tornato: niente frase").doesNotContainKey("painBack");
    }

    /**
     * <b>La X di un dolore rimette le sedute, e lo dice dove l'atleta è</b> (03/11, Luca: «La X di un dolore rimette le
     * sedute»). La frase torna nel flash e la pagina la scrive sopra all'elenco, con una riga per seduta: quella
     * alleggerita con i suoi km, quella tolta di nuovo in programma.
     */
    @Test
    @DisplayName("la X che rimette le sedute lo dice sopra all'elenco, una riga per seduta")
    void theXSaysWhichSessionsCameBack() {
        HistoryPages.Storico storico = withPains();
        app.myono.service.CoachOperations.SessionsBack back = new app.myono.service.CoachOperations.SessionsBack(
                "Ginocchio, lato destro: l'hai tolto dai dolori, quindi le sedute che avevo cambiato per lui tornano come"
                        + " erano:",
                List.of("Ripetute, venerdì 06/11: 9 km", "Corsa, sabato 07/11: di nuovo in programma"));
        when(storico.chat.forgetPain(HistoryPages.ATHLETE, BodyArea.KNEE, BodyArea.Side.RIGHT))
                .thenReturn(java.util.Optional.of(back));

        BodyPages.Answer gone = storico.post("/storico/dolori/delete", "area", "KNEE", "side", "RIGHT");
        assertThat(gone.flash()).containsEntry("painBack", back);

        String page = storico.render(storico.get("/storico/infortuni", gone.flash()));
        String said = TemplatePages.element(page, "class=\"alert alert-notice pain-back\"");
        assertThat(said).contains("role=\"status\"").contains("data-arrive-here")
                .contains("l&#39;hai tolto dai dolori").contains("<li>Ripetute, venerdì 06/11: 9 km</li>")
                .contains("<li>Corsa, sabato 07/11: di nuovo in programma</li>");
        assertThat(page.indexOf("pain-back")).as("sopra all'elenco").isLessThan(page.indexOf("id=\"elenco\""));
        assertThat(storico.render(storico.get("/storico/infortuni"))).doesNotContain("pain-back");
    }
}
