package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Luca, 03/11, con «Sostituisci per oggi» aperto e la tastiera su: <i>«Campo di inserimento del nome esercizio sostituito deve
 * essere come gli altri, ed evidente, senza dover spuntare per vederlo»</i>. Il nome sta dentro la carta «Non è nell'elenco?
 * Scrivilo», e la regola del pallino della carta (`.plan-create-choice-card input`, 20 per 20, in fondo a destra) prendeva
 * anche lui: un cerchio vuoto accanto al pallino, che diventava un campo solo dopo la spunta. Chiesto alla cascata.
 */
class TheSwapNameIsAFieldTest {

    @Test
    @DisplayName("il nome da scrivere è un campo a tutta larghezza sotto il titolo, non un pallino da 20")
    void theNameIsAField() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> name = Cascade.chain("html", "body", "dialog.trend-dialog.checkin-dialog.replace-dialog",
                "form.plan-edit-sheet.checkin-form", "label.plan-create-choice-card.replace-other",
                "span.plan-create-choice-body", "input.replace-other-name");
        for (Cascade.Context context : new Cascade.Context[] {Cascade.Context.PHONE, Cascade.Context.PHONE_WITHOUT_SCRIPT}) {
            assertThat(css.winner(name, "width", context).value()).isEqualTo("100%");
            assertThat(css.winner(name, "height", context).value()).isEqualTo("auto");
            assertThat(css.winner(name, "order", context).value()).isEqualTo("0");
            assertThat(css.winner(name, "margin", context).value()).isEqualTo("8px 0 0");
        }
    }
}
