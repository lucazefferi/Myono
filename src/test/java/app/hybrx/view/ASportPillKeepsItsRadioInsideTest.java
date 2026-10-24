package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il radio di una pastiglia delle discipline sta dentro alla pastiglia (24/10). Luca, con la cattura del foglio
 * «Aggiungi una scheda a un giorno» spostato a meta' fuori dallo schermo: <i>«Quando clicco aggiungi una scheda e poi
 * clicco camminata succede questo»</i>. Il radio e' nascosto e assoluto ({@code .programme-pill input}), la pastiglia
 * non era posizionata: il radio si metteva rispetto al {@code <dialog>}, e con sei discipline quello della pastiglia
 * scorsa fuori vista stava oltre il bordo del foglio. Toccandola il browser lo portava in vista, e il foglio scorreva di
 * 329 punti (misurato a 360 con sei pastiglie).
 */
class ASportPillKeepsItsRadioInsideTest {

    @Test
    @DisplayName("la pastiglia e' il contenitore del suo radio, nel foglio come in «Scegli la scheda»")
    void thePillHoldsItsRadio() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> pill = Cascade.chain("html", "body", "main.app-shell", "dialog.checkin-dialog",
                "div.checkin-form", "div.record-sheet-body.schedule-plan-sheet",
                "nav.programme-kinds.sport-chips.schedule-plan-sports", "label.programme-pill.sport-chip");
        List<Cascade.El> radio = Cascade.chain("html", "body", "main.app-shell", "dialog.checkin-dialog",
                "div.checkin-form", "div.record-sheet-body.schedule-plan-sheet",
                "nav.programme-kinds.sport-chips.schedule-plan-sports", "label.programme-pill.sport-chip",
                "input[type][name]");

        assertThat(css.winner(radio, "position", Cascade.Context.PHONE).value()).isEqualTo("absolute");
        assertThat(css.winner(pill, "position", Cascade.Context.PHONE)).as("nessuna regola posiziona la pastiglia")
                .isNotNull();
        assertThat(css.winner(pill, "position", Cascade.Context.PHONE).value()).isEqualTo("relative");
    }
}
