package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Le sette pillole di «Questa settimana» (05/11, Luca, sul mock: «Allineati a sinistra al numero sopra», «tutti i giorni passati
 * color dettaglio, giorno attuale color accento», «I giorni passati tutti alti uguali solo il giorno attuale più alto», e prima
 * «Fallo un po più piccolo ora è troppo vicino ai bordi laterali, mantieni altezza uguale»). Chiesto alla cascata, sulla catena
 * vera della tessera.
 */
class TheWeekPillsSayWhenTest {

    private static List<Cascade.El> pill(String state) {
        return Cascade.chain("html", "body", "main.app-shell", "div.condition-numbers", "div.tiles.tiles-twin",
                "div.tile.tile-wide.tile-photo.tile-week", "span.tile-value.week-split", "span.week-row.is-programme",
                "span.week-cols", "span.week-col." + state);
    }

    @Test
    @DisplayName("passati nel dettaglio e bassi, oggi nell'accento e più alto, futuri grigi e bassi")
    void theColoursAndTheHeights() throws Exception {
        Cascade css = Cascade.app();
        assertThat(css.winner(pill("is-past"), "background", Cascade.Context.PHONE).value()).isEqualTo("var(--accent-2)");
        assertThat(css.winner(pill("is-today"), "background", Cascade.Context.PHONE).value()).isEqualTo("var(--accent)");
        assertThat(css.winner(pill("is-future"), "background", Cascade.Context.PHONE).value()).contains("var(--ink)")
                .doesNotContain("accent");
        assertThat(Cascade.px(css.winner(pill("is-past"), "height", Cascade.Context.PHONE))).isEqualTo(18);
        assertThat(Cascade.px(css.winner(pill("is-future"), "height", Cascade.Context.PHONE))).isEqualTo(18);
        assertThat(Cascade.px(css.winner(pill("is-today"), "height", Cascade.Context.PHONE))).isEqualTo(27);
    }

    @Test
    @DisplayName("la riga parte dal bordo del numero e lascia spazio a destra: niente margine a sinistra, più stretta della tessera")
    void theRowStartsUnderTheNumber() throws Exception {
        Cascade css = Cascade.app();
        List<Cascade.El> row = pill("is-today").subList(0, pill("is-today").size() - 1);
        assertThat(css.winner(row, "width", Cascade.Context.PHONE).value()).isEqualTo("82%");
        assertThat(Cascade.px(css.winner(row, "margin-left", Cascade.Context.PHONE))).as("allineata al numero").isZero();
    }
}
