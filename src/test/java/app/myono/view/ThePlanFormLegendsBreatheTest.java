package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Le domande di «Nuovo piano» staccate dalle loro pastiglie (25/11, Luca: <i>«le etichette di tutti i bottoni sono troppo
 * vicine ai bottoni»</i>, <i>«basta mettere un po di spazio tra etichetta e bottone»</i>). Le legende del modulo non
 * avevano margine sotto, e la pastiglia toccava la domanda; un campo con la sua {@code label} ne ha 8. «Che cos'è» del
 * foglio della gara resta a 16, deciso il 25/10.
 */
class ThePlanFormLegendsBreatheTest {

    @Test
    @DisplayName("ogni legenda di «Nuovo piano» ha 8 punti d'aria sopra alle pastiglie")
    void everyQuestionStandsApartFromItsPills() throws IOException {
        Cascade css = Cascade.app();
        for (String fieldset : List.of("fieldset.programme-goals", "fieldset.programme-start",
                "fieldset.programme-days-choice", "fieldset.programme-days-off")) {
            List<Cascade.El> legend = Cascade.chain("html", "body", "main.app-shell",
                    "form.card.programme-setup.plan-form", fieldset, "legend");
            assertThat(css.winner(legend, "margin-bottom", Cascade.Context.PHONE))
                    .as("la legenda di %s", fieldset).isNotNull()
                    .extracting(Cascade.Winner::value).isEqualTo("8px");
        }
        List<Cascade.El> kinds = Cascade.chain("html", "body", "main.app-shell", "dialog.checkin-dialog",
                "div.checkin-form", "div.record-sheet-body", "form.programme-setup.event-sheet-form",
                "fieldset.event-step", "fieldset.programme-kinds.event-kinds", "legend");
        assertThat(css.winner(kinds, "margin-bottom", Cascade.Context.PHONE).value()).as("«Che cos'è»").isEqualTo("16px");
    }
}
