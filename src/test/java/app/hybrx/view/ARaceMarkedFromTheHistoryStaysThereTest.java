package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Una gara segnata dallo storico resta sullo storico (taglio 8, D2, e la critica al piano R4).
 *
 * <p><b>Prima.</b> «+ Aggiungi una gara, evento o obiettivo» dello storico mandava a {@code POST /events}, e
 * {@code add} rimandava sempre a {@code /programma#gare}: una gara di un anno fa, salvata, spariva su una
 * pagina dove non c'è; un nome di soli spazi tornava su {@code /programma} con il foglio e la frase, lontano
 * da dove si era partiti (riprodotto il 26/09, {@code t8/rifiuti.mjs} R3). È il difetto del taglio 5 («il
 * foglio manuale che dallo storico finiva sulla home»), su un altro foglio. Chiesto così: <i>«se inserisco
 * una gara passata… serve solo per metterla a storico»</i>.
 */
class ARaceMarkedFromTheHistoryStaysThereTest {

    private static String[] form(String day, String kind, String title) {
        // Una gara dice il suo sport dal 01/11 (M6): il foglio lo manda sempre.
        return new String[] {"eventOn", day, "kind", kind, "title", title, "sport", "RUNNING", "from", "storico"};
    }

    @Test
    @DisplayName("una gara gia' corsa segnata dallo storico: si resta sullo storico, e la frase lo dice")
    void aPastRaceStaysOnTheHistory() {
        HistoryPages.Storico storico = new HistoryPages.Storico();

        BodyPages.Answer saved = storico.post("/events",
                form(HistoryPages.TODAY.minusDays(300).toString(), "RACE", "Mezza di Reggio Emilia"));

        assertThat(saved.redirect()).isEqualTo("/storico/gare");
        assertThat(saved.flash()).containsEntry("successKey", "races.added")
                .doesNotContainKey("programmeOffer");
        assertThat(storico.render(storico.follow(saved)))
                .as("la frase disegnata dalla pagina: la riga puo' stare a pagina tre")
                .contains("Gara segnata: la trovi qui");
    }

    @Test
    @DisplayName("una data futura, di oggi o un intervento: su «Gare, eventi e obiettivi» come prima")
    void whatTheHistoryDoesNotShowGoesToTheProgramme() {
        HistoryPages.Storico storico = new HistoryPages.Storico();

        assertThat(storico.post("/events", form(HistoryPages.TODAY.plusDays(40).toString(), "RACE", "Hyrox Milano"))
                .redirect()).isEqualTo("/programma#gare");
        assertThat(storico.post("/events", form(HistoryPages.TODAY.toString(), "RACE", "5k del parco"))
                .redirect()).as("oggi: lo storico mostra le passate").isEqualTo("/programma#gare");
        assertThat(storico.post("/events", form(HistoryPages.TODAY.minusDays(20).toString(), "SURGERY", "Menisco"))
                .redirect()).as("un intervento non sta sullo storico delle gare").isEqualTo("/programma#gare");
    }

    @Test
    @DisplayName("un rifiuto dallo storico: il foglio si riapre sullo storico, con la frase dentro")
    void aRefusalReopensTheSheetOnTheHistory() {
        HistoryPages.Storico storico = new HistoryPages.Storico();

        BodyPages.Answer refused = storico.post("/events",
                form(HistoryPages.TODAY.minusDays(3).toString(), "RACE", "   "));

        assertThat(refused.redirect()).isEqualTo("/storico/gare?aggiungi=true#event-sheet");
        assertThat(refused.flash()).containsEntry("eventError", "event.error.incomplete");
        String page = storico.render(storico.follow(refused));
        String sheet = TemplatePages.element(page, "id=\"event-sheet\"");
        assertThat(sheet).contains(" open=\"open\"").contains("Servono il giorno e il nome")
                .as("e manda ancora da dove parte").contains("name=\"from\" value=\"storico\"")
                .as("una volta sola: il secondo tocco su «Fissa la data» era una seconda gara (R8)")
                .containsPattern("<form id=\"event-sheet-form\"[^>]*data-send-once");
    }

    @Test
    @DisplayName("il limite dei 30 all'ora, dallo storico, torna allo storico (R4)")
    void theHourlyPaceComesBackToo() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        when(storico.limiter.tryConsumeFor(any(), any(), anyLong(), any())).thenReturn(false);

        BodyPages.Answer refused = storico.post("/events",
                form(HistoryPages.TODAY.minusDays(3).toString(), "RACE", "Mezza"));

        assertThat(refused.redirect()).isEqualTo("/storico/gare?aggiungi=true#event-sheet");
        assertThat(refused.flash()).containsEntry("eventError", "event.error.tooFast");
    }
}
