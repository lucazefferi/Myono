package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.view.Cascade.Context;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Le due schede con la foto si dividono l'altezza del riquadro dell'anello (dal 30/09, {@link TheRingSetsTheHeightTest}:
 * fino ad allora avevano una misura fissa, 134 punti e 128 con passi e sonno, e allungavano la fila oltre l'anello). Dentro, la riga dell'anello prende
 * quello che resta e l'anello prende la larghezza che le cifre lasciano, fino a dove lo ferma l'altezza; e le
 * informazioni a destra sono alte quanto lui (<i>«il cerchio grosso come le informazioni, allineato al bordo
 * alto e a quello basso»</i>).
 */
class TheCaloriesTileFillsItselfTest {

    private static final List<Cascade.El> COLUMN = Cascade.chain("html", "body", "main.app-shell", "section.card",
            "div.condition-numbers");
    private static final String SPRINT = "div.tile.tile-wide.tile-burn";

    private static List<Cascade.El> with(List<Cascade.El> chain, String spec) {
        List<Cascade.El> longer = new java.util.ArrayList<>(chain);
        longer.add(Cascade.El.of(spec));
        return longer;
    }

    private static List<Cascade.El> tile(String tiles) {
        return with(with(COLUMN, tiles), SPRINT);
    }

    @Test
    @DisplayName("le schede non hanno una misura loro: si allungano fino all'altezza che da' l'anello")
    void theTilesTakeTheRingsHeight() throws IOException {
        Cascade css = Cascade.app();
        for (Context where : List.of(Context.PHONE, Context.PHONE_WITHOUT_SCRIPT)) {
            for (String tiles : List.of("div.tiles", "div.tiles.tiles-with-pair")) {
                assertThat(css.winner(tile(tiles), "align-self", where).value()).isEqualTo("stretch");
                assertThat(css.winner(tile(tiles), "min-height", where)).as("nessuna misura minima").isNull();
            }
        }
    }

    @Test
    @DisplayName("la scheda e' una colonna e la riga dell'anello prende lo spazio che avanza, con un minimo")
    void theRowTakesWhatIsLeft() throws IOException {
        Cascade css = Cascade.app();
        for (Context where : List.of(Context.PHONE, Context.PHONE_WITHOUT_SCRIPT)) {
            List<Cascade.El> tile = tile("div.tiles");
            assertThat(css.winner(tile, "display", where).value()).isEqualTo("flex");
            assertThat(css.winner(tile, "flex-direction", where).value()).isEqualTo("column");
            List<Cascade.El> row = with(tile, "span.kcal-row");
            assertThat(css.winner(row, "flex-grow", where).value()).isEqualTo("1");
            assertThat(Cascade.px(css.winner(row, "min-height", where))).isEqualTo(46);
        }
    }

    @Test
    @DisplayName("il cerchio e le informazioni hanno la stessa altezza: due colonne, le informazioni si allungano e si dividono lo spazio")
    void theRingAndTheFiguresAreAsTallAsEachOther() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> row = with(tile("div.tiles"), "span.kcal-row");
        List<Cascade.El> ring = with(row, "svg.kcal-ring");
        List<Cascade.El> legend = with(row, "span.kcal-legend");
        List<Cascade.El> figure = with(with(legend, "span.kcal-line.kcal-active"), "b");
        assertThat(css.winner(row, "display", Context.PHONE).value()).isEqualTo("grid");
        assertThat(css.winner(ring, "max-width", Context.PHONE).value()).as("il tetto e' l'altezza della riga").contains("cqh");
        assertThat(css.winner(ring, "aspect-ratio", Context.PHONE).value()).as("quadrato").isEqualTo("1");
        assertThat(css.winner(legend, "align-self", Context.PHONE).value()).as("alto quanto il cerchio").isEqualTo("stretch");
        assertThat(css.winner(legend, "justify-content", Context.PHONE).value())
                .as("la prima cifra in alto, l'ultima riga in basso").isEqualTo("space-between");
        // Luca, 07/12: «aumenta un po i margini superiori e inferiori di calorie attive e basali, devono essere più vicine alla
        // mediana orizzontale del cerchio». Un rientro in proporzione alla riga dell'anello, che cresce con il telefono: a 360 fra le due cifre restano 9 punti.
        assertThat(css.winner(legend, "padding-top", Context.PHONE).value()).isEqualTo("6cqh");
        assertThat(css.winner(legend, "padding-bottom", Context.PHONE).value()).isEqualTo("6cqh");
        assertThat(css.winner(figure, "font-size", Context.PHONE).value()).as("le cifre seguono la riga").contains("cqw");
    }
}
