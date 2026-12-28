package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Le domande dei fogli delle date staccate dalle loro pastiglie (25/11, Luca: <i>«le etichette di tutti i bottoni sono troppo
 * vicine ai bottoni»</i>, <i>«basta mettere un po di spazio tra etichetta e bottone»</i>). Le legende non avevano margine
 * sotto, e la pastiglia toccava la domanda; un campo con la sua {@code label} ne ha 8. «Che cos'è» del foglio della gara resta
 * a 16, deciso il 25/10. «Nuovo piano», da cui era partita la richiesta, non ha più legende dal 28/12.
 */
class ThePlanFormLegendsBreatheTest {

    @Test
    @DisplayName("i giorni di «Nuova seduta» hanno 8 punti d'aria sopra alle pastiglie, e «Che cos'è» ne ha 16")
    void everyQuestionStandsApartFromItsPills() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> days = Cascade.chain("html", "body", "main.app-shell", "dialog.checkin-dialog",
                "form.programme-setup.event-sheet-form", "fieldset.programme-days-off.agenda-new-days", "legend");
        assertThat(css.winner(days, "margin-bottom", Cascade.Context.PHONE).value()).as("i giorni").isEqualTo("8px");
        List<Cascade.El> kinds = Cascade.chain("html", "body", "main.app-shell", "dialog.checkin-dialog",
                "div.checkin-form", "div.record-sheet-body", "form.programme-setup.event-sheet-form",
                "fieldset.event-step", "fieldset.programme-kinds.event-kinds", "legend");
        assertThat(css.winner(kinds, "margin-bottom", Cascade.Context.PHONE).value()).as("«Che cos'è»").isEqualTo("16px");
    }
}
