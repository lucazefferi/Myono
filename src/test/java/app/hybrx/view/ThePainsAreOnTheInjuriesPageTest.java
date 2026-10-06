package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.BodyArea;
import app.hybrx.repository.PainReportRepository.PainReport;

/**
 * <b>I dolori aperti stanno nella pagina «Dolori e infortuni», separati dagli infortuni veri</b> (Luca, 06/10: «salvare
 * a db i dolori nella stessa sezione infortuni [...] categorizzarli come dolore lieve medio alto tenendoli separati da
 * vero infortunio», e «dai la possibilità di cancellare dolori allo user»). Dal più forte: la zona, la fascia, il numero,
 * la X; nel foglio la barra del numero di adesso, e da 3 in su «Segnalo fra gli infortuni». Senza dolori la pagina è
 * quella di prima.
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
    @DisplayName("dal più forte: il ginocchio a 5 «medio» prima della zona lombare a 2 «lieve», sopra gli infortuni")
    void thePainsComeFirstFromTheStrongest() {
        HistoryPages.Storico storico = withPains();

        String page = storico.render(storico.get("/storico/infortuni"));

        assertThat(page).contains(">Dolori e infortuni</h1>").contains(">Dolori</h2>").contains(">Infortuni</h2>");
        int knee = page.indexOf(">Ginocchio, lato destro<");
        int back = page.indexOf(">Zona lombare<");
        int injuries = page.indexOf(">Infortuni</h2>");
        assertThat(knee).isPositive().isLessThan(back);
        assertThat(back).isLessThan(injuries).isLessThan(page.indexOf("Tendinite achillea destra"));
        String kneeRow = page.substring(page.lastIndexOf("<li", knee), page.indexOf("<dialog", knee));
        assertThat(kneeRow).contains("pain-moderate").contains(">medio<").contains(">5<small>su 10</small>")
                .contains("action=\"/storico/dolori/delete\"").contains("name=\"area\" value=\"KNEE\"")
                .contains("name=\"side\" value=\"RIGHT\"")
                .contains("data-confirm=\"Vuoi togliere “Ginocchio, lato destro” dai dolori?\"");
        assertThat(page.substring(back, injuries)).contains(">lieve<").contains("pain-mild");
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

    @Test
    @DisplayName("senza dolori aperti la pagina è quella di prima: niente «Dolori», niente due titoli")
    void withoutPainsThePageIsAsBefore() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        storico.injury("Tendinite achillea destra", 13, null);

        String page = storico.render(storico.get("/storico/infortuni"));

        assertThat(page).doesNotContain("id=\"dolori\"").doesNotContain(">Dolori</h2>")
                .doesNotContain(">Infortuni</h2>").contains("Tendinite achillea destra");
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
        verify(storico.painRows).forget(HistoryPages.ATHLETE, BodyArea.KNEE, BodyArea.Side.RIGHT);
        verify(storico.painRows, org.mockito.Mockito.times(1)).forget(any(), any(), any());
    }
}
