package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.AthleteEvent;

/**
 * La durata stimata di una gara: «1.0» nelle ore è una frase, non una pagina non trovata (taglio 8, D11, e la
 * critica al piano E7).
 *
 * <p><b>Prima.</b> Riprodotto il 26/09 ({@code t8/cinque.mjs}): {@code expectedHours=1.0} → <b>404</b>. Le
 * caselle erano numeriche, il browser dice valido «1.0», e il binding di {@code Short} falliva prima
 * dell'handler: tutto quello che si era scritto, perso - dal foglio d'aggiunta e dalla correzione, sullo
 * storico e su «Gare, eventi e obiettivi». E oltre 1440 minuti in tutto la durata diventava {@code null} in
 * silenzio. I minuti restano accettati fino a 1440, come prima (E7): stringerli a 59 sarebbe stato un
 * rifiuto nuovo che nessuno ha deciso.
 */
class ADecimalInTheRaceDurationIsSaidTest {

    @Test
    @DisplayName("il foglio d'aggiunta con «1.0» nelle ore: la frase nel foglio, niente scritto, nessun 404")
    void theAddSheetSaysIt() {
        HistoryPages.Storico storico = new HistoryPages.Storico();

        BodyPages.Answer sent = storico.post("/events", "eventOn", "2026-08-22", "kind", "RACE", "sport", "RUNNING",
                "title", "Mezza di Verona", "expectedHours", "1.0", "expectedMinutes", "45", "from", "storico");

        assertThat(sent.status()).isEqualTo(302);
        assertThat(sent.flash()).containsEntry("eventError", "event.error.duration");
        assertThat(sent.redirect()).isEqualTo("/storico/gare?aggiungi=true#event-sheet");
        verify(storico.eventRows, never()).save(any());
        assertThat(TemplatePages.element(storico.render(storico.follow(sent)), "id=\"event-sheet\""))
                .contains(" open=\"open\"").contains("La durata in numeri interi");
    }

    @Test
    @DisplayName("la correzione dallo storico con «1.0»: il foglio della gara, la frase, la gara com'era")
    void theCorrectionSaysIt() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        AthleteEvent verona = storico.race("Mezza di Verona", 35);

        BodyPages.Answer sent = storico.post("/events/" + verona.getId(), "eventOn", "2026-08-22",
                "kind", "RACE", "sport", "RUNNING", "title", "Mezza di Verona (2)", "expectedHours", "1.0", "from", "storico");

        assertThat(sent.status()).isEqualTo(302);
        assertThat(sent.flash()).containsEntry("raceError", "event.error.duration");
        assertThat(verona.getTitle()).isEqualTo("Mezza di Verona");
    }

    @Test
    @DisplayName("90 minuti restano 90 minuti (E7); 24 ore e 30 minuti sono un rifiuto, non un null")
    void theMinutesKeepTheirRoom() {
        // Una gara fra cinque settimane: una passata non si corregge più (04/11), e la durata si scrive prima.
        HistoryPages.Storico storico = new HistoryPages.Storico();
        AthleteEvent verona = storico.race("Mezza di Verona", -35);
        String day = HistoryPages.TODAY.plusDays(35).toString();

        storico.post("/events/" + verona.getId(), "eventOn", day, "kind", "RACE", "sport", "RUNNING",
                "title", "Mezza di Verona", "expectedHours", "", "expectedMinutes", "90", "from", "programma");
        assertThat(verona.getExpectedMinutes()).isEqualTo((short) 90);

        BodyPages.Answer tooLong = storico.post("/events/" + verona.getId(), "eventOn", day,
                "kind", "RACE", "sport", "RUNNING", "title", "Mezza di Verona", "expectedHours", "24", "expectedMinutes", "30",
                "from", "programma");
        assertThat(tooLong.flash()).containsEntry("raceError", "event.error.duration");
        assertThat(verona.getExpectedMinutes()).isEqualTo((short) 90);
    }

    @Test
    @DisplayName("le caselle portano la forma del server, e i minuti fino a 1440")
    void theBoxesCarryTheServersShape() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        storico.race("Mezza di Verona", 35);
        String page = storico.render(storico.get("/storico/gare", "aggiungi", "true"));

        String hours = TemplatePages.element(page, "id=\"event-hours\"");
        String minutes = TemplatePages.element(page, "id=\"event-minutes\"");
        assertThat(hours).contains("type=\"text\"")
                .contains("pattern=\"" + app.hybrx.dto.EffectiveTimeForm.HOURS_PATTERN + "\"");
        assertThat(minutes).contains("type=\"text\"").contains("maxlength=\"4\"")
                .contains("pattern=\"" + app.hybrx.dto.EventDuration.MINUTES_PATTERN + "\"");
        assertThat(java.util.regex.Pattern.matches(app.hybrx.dto.EventDuration.MINUTES_PATTERN, "1440")).isTrue();
        assertThat(java.util.regex.Pattern.matches(app.hybrx.dto.EventDuration.MINUTES_PATTERN, "1441")).isFalse();
        assertThat(java.util.regex.Pattern.matches(app.hybrx.dto.EventDuration.MINUTES_PATTERN, "90")).isTrue();
    }
}
