package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.EventKind;

/**
 * Il foglio «Fissa una gara o un evento» piu' adatto al telefono (24/10, Luca: <i>«Vorrei cambiare questa schermata per
 * renderlo più mobile friendly»</i>, e dai mock la B). I cinque tipi sono tessere in una fila, con la sagoma sopra e la
 * parola sotto - erano tre pastiglie maiuscole e due sotto -; via il titolo «La data che fissi»; il giorno e il nome con
 * la loro sagoma nel campo, e il giorno resta il primo (Luca, alla domanda: <i>«Il giorno, come avevi deciso»</i>).
 * Misurato a 360: cinque tessere da 59 per 64, «Intervento» intero.
 */
class TheEventSheetFitsAPhoneTest {

    @Test
    @DisplayName("cinque tessere con la loro sagoma, niente «La data che fissi», il giorno prima del nome")
    void theSheetReadsAsTheMock() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        String page = storico.render(storico.get("/storico/gare", "aggiungi", "true"));
        String sheet = TemplatePages.element(page, "id=\"event-sheet\"");

        String kinds = TemplatePages.element(sheet, "class=\"programme-kinds event-kinds\"");
        for (EventKind kind : EventKind.values()) {
            assertThat(kinds).as("la tessera di %s", kind).contains("value=\"" + kind.name() + "\"");
        }
        assertThat(kinds.split("<svg", -1)).as("una sagoma per tessera").hasSize(EventKind.values().length + 1);
        assertThat(sheet).doesNotContain("La data che fissi");
        assertThat(sheet.indexOf("id=\"event-day\"")).as("il giorno prima del nome")
                .isLessThan(sheet.indexOf("id=\"event-title\""));
        assertThat(sheet).containsPattern("<span class=\"event-field\">\\s*<svg[^>]*>[\\s\\S]*?</svg>\\s*<input id=\"event-day\"");
    }

    @Test
    @DisplayName("una fila da cinque, la parola in minuscolo, la scelta piena nell'accento")
    void theTilesAreOneRow() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> row = Cascade.chain("html", "body", "main.app-shell", "dialog.checkin-dialog",
                "div.checkin-form", "div.record-sheet-body", "form.programme-setup.event-sheet-form",
                "fieldset.event-step", "fieldset.programme-kinds.event-kinds");
        List<Cascade.El> tile = new java.util.ArrayList<>(row);
        tile.add(Cascade.El.of("label.programme-pill"));
        Cascade.Context phone = Cascade.Context.PHONE;
        assertThat(css.winner(row, "display", phone).value()).isEqualTo("grid");
        assertThat(css.winner(row, "grid-template-columns", phone).value()).isEqualTo("repeat(5, minmax(0, 1fr))");
        assertThat(css.winner(tile, "text-transform", phone).value()).isEqualTo("none");
        assertThat(css.winner(tile, "flex-direction", phone).value()).isEqualTo("column");
        assertThat(css.winner(tile, "position", phone).value()).as("il radio sta nella tessera").isEqualTo("relative");
    }

    /** «Che cos'e'» staccato dalle tessere (25/10, Luca: «Allontana un po' "che cosa è"»), nei due fogli: quello che fissa e quello che corregge. */
    @Test
    @DisplayName("la legenda «Che cos'è» ha aria sotto, nel foglio che fissa e in quello che corregge")
    void theQuestionStandsApartFromTheTiles() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> adding = Cascade.chain("html", "body", "main.app-shell", "dialog.checkin-dialog",
                "div.checkin-form", "div.record-sheet-body", "form.programme-setup.event-sheet-form",
                "fieldset.event-step", "fieldset.programme-kinds.event-kinds", "legend");
        List<Cascade.El> fixing = Cascade.chain("html", "body", "main.app-shell", "section#gare.card", "ul.record-list",
                "li.record-tile.event-row", "dialog.checkin-dialog.event-edit-sheet", "div.checkin-form",
                "div.record-sheet-body", "form.programme-setup.event-sheet-form", "fieldset.programme-kinds.event-kinds",
                "legend");
        assertThat(css.winner(adding, "margin-bottom", Cascade.Context.PHONE).value()).isEqualTo("16px");
        assertThat(css.winner(fixing, "margin-bottom", Cascade.Context.PHONE).value()).isEqualTo("16px");
    }
}
