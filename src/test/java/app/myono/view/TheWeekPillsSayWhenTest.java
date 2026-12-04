package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Le sette pillole di «Questa settimana» (05/11, Luca, sul mock: «Allineati a sinistra al numero sopra», «tutti i giorni passati
 * color dettaglio, giorno attuale color accento», «I giorni passati tutti alti uguali solo il giorno attuale più alto», e prima
 * «Fallo un po più piccolo ora è troppo vicino ai bordi laterali, mantieni altezza uguale»; il 03/12 di nuovo larghe quanto la
 * tessera e più grandi di un quinto). Chiesto alla cascata, sulla catena vera della tessera.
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
        assertThat(Cascade.px(css.winner(pill("is-past"), "height", Cascade.Context.PHONE))).isEqualTo(22);
        assertThat(Cascade.px(css.winner(pill("is-future"), "height", Cascade.Context.PHONE))).isEqualTo(22);
        assertThat(Cascade.px(css.winner(pill("is-today"), "height", Cascade.Context.PHONE))).isEqualTo(33);
    }

    @Test
    /**
     * Dal 03/12 la fila è larga quanto la tessera, con la stessa aria ai due lati (Luca: «Ingrandiscila e portala a stessa
     * distanza da bordo sx e bordo dx, ingrandisci proporzionalmente»): fino ad allora quattro quinti, con l'aria tutta a destra.
     * Misurata nel browser a 390: 9 punti per lato.
     */
    @DisplayName("la riga parte dal bordo del numero ed è larga quanto la tessera: la stessa aria a sinistra e a destra")
    void theRowStartsUnderTheNumber() throws Exception {
        Cascade css = Cascade.app();
        List<Cascade.El> row = pill("is-today").subList(0, pill("is-today").size() - 1);
        assertThat(css.winner(row, "width", Cascade.Context.PHONE).value()).isEqualTo("100%");
        assertThat(Cascade.px(css.winner(row, "margin-left", Cascade.Context.PHONE))).as("allineata al numero").isZero();
    }
}
