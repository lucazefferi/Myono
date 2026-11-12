package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Una gara segnata dal «Nuovo piano» torna al piano, con lei scelta (24/10, Luca: «se non ci sono gare devi dare la
 * possibilita' di crearla con un collegamento», e il ritorno «al piano, gara gia' scelta»). Senza {@code from=piano}
 * {@code POST /events} rimandava sempre a «Gare, eventi e obiettivi»: il piano lasciato a meta' restava indietro, e la
 * domanda «Vuoi collegarlo a un piano?» chiedeva quello che si stava gia' facendo.
 */
class ARaceMarkedFromThePlanGoesBackToItTest {

    private static String[] form(String day, String title, String from) {
        return new String[] {"eventOn", day, "kind", "RACE", "sport", "RUNNING", "title", title, "from", from};
    }

    @Test
    @DisplayName("salvata dal «Nuovo piano»: si torna li', con ?gara= e nessuna domanda «Vuoi collegarlo»")
    void aRaceGoesBackToTheNewPlan() {
        HistoryPages.Storico storico = new HistoryPages.Storico();

        BodyPages.Answer saved = storico.post("/events",
                form(HistoryPages.TODAY.plusDays(40).toString(), "Hyrox Milano", "piano"));

        assertThat(saved.redirect()).matches("/piani/schede/nuovo\\?gara=[0-9a-f-]{36}");
        assertThat(saved.flash()).doesNotContainKey("linkEvent");
    }

    @Test
    @DisplayName("da «Modifica il piano» si torna a quel piano; un valore che non e' un id va dove andava sempre")
    void aRaceGoesBackToTheEditedPlan() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        UUID plan = UUID.randomUUID();

        assertThat(storico.post("/events", form(HistoryPages.TODAY.plusDays(40).toString(), "Hyrox", "piano:" + plan))
                .redirect()).startsWith("/piani/" + plan + "/modifica?gara=");
        assertThat(storico.post("/events", form(HistoryPages.TODAY.plusDays(40).toString(), "Hyrox", "piano://x"))
                .redirect()).isEqualTo("/programma#gare");
    }

    @Test
    @DisplayName("un rifiuto riapre il foglio sul piano, con la frase dentro e la bozza ripresa (?bozza)")
    void aRefusalReopensTheSheetOnThePlan() {
        HistoryPages.Storico storico = new HistoryPages.Storico();

        BodyPages.Answer refused = storico.post("/events",
                form(HistoryPages.TODAY.plusDays(40).toString(), "   ", "piano"));

        assertThat(refused.redirect()).isEqualTo("/piani/schede/nuovo?bozza=1#event-sheet");
        assertThat(refused.flash()).containsEntry("eventError", "event.error.incomplete");
    }

    @Test
    @DisplayName("i giorni del foglio in maiuscolo, LUN MAR; le schede di un'altra disciplina nascoste solo con lo script")
    void theSheetReadsAsAsked() throws java.io.IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> day = Cascade.chain("html", "body", "main.app-shell.plans-page.schedule-plan",
                "dialog.checkin-dialog", "div.checkin-form", "div.record-sheet-body.schedule-plan-sheet",
                "div.plan-filter.schedule-plan-days", "label.programme-pill");
        assertThat(css.winner(day, "text-transform", Cascade.Context.PHONE).value()).isEqualTo("uppercase");

        String[] sheet = {"html", "body", "main.app-shell.plans-page.schedule-plan", "dialog.checkin-dialog",
            "div.checkin-form", "div.record-sheet-body.schedule-plan-sheet", "div.schedule-plan-goals"};
        List<Cascade.El> hidden = Cascade.chain(append(sheet, "label.schedule-plan-goal[data-sport]"));
        List<Cascade.El> shown = Cascade.chain(append(sheet, "label.schedule-plan-goal.is-shown[data-sport]"));
        assertThat(css.winner(hidden, "display", Cascade.Context.PHONE).value()).isEqualTo("none");
        assertThat(css.winner(shown, "display", Cascade.Context.PHONE).value()).isEqualTo("flex");
        assertThat(css.winner(hidden, "display", Cascade.Context.PHONE_WITHOUT_SCRIPT).value())
                .as("senza script le pastiglie non ci sono, e le schede si vedono tutte").isEqualTo("flex");
    }

    private static String[] append(String[] chain, String last) {
        String[] longer = java.util.Arrays.copyOf(chain, chain.length + 1);
        longer[chain.length] = last;
        return longer;
    }
}
