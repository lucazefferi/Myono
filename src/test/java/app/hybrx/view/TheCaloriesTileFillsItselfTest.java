package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.hybrx.view.Cascade.Context;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Le due schede con la foto hanno una misura fissa, quella che serve a «Questa settimana» con la sua riga e
 * «e altre N» (Luca, 28/09: <i>«devono avere dimensione fissa adatta a ospitare tutte le informazioni
 * necessarie, deve solo abbassarsi quando importati anche passi e sonno. Ottimizzate per avere i font e
 * l'anello piu' grandi possibile»</i>): 134 punti, e 128 con passi e sonno. Dentro, la riga dell'anello prende
 * quello che resta e l'anello prende la larghezza che le cifre lasciano, fino a dove lo ferma l'altezza; e le
 * informazioni a destra sono alte quanto lui (<i>«il cerchio grosso come le informazioni, allineato al bordo
 * alto e a quello basso»</i>).
 */
class TheCaloriesTileFillsItselfTest {

    private static final List<Cascade.El> COLUMN = Cascade.chain("html", "body", "main.app-shell", "section.card",
            "div.condition-numbers");
    private static final String SPRINT = "div.tile.tile-wide.tile-photo.tile-photo-sprint";

    private static List<Cascade.El> with(List<Cascade.El> chain, String spec) {
        List<Cascade.El> longer = new java.util.ArrayList<>(chain);
        longer.add(Cascade.El.of(spec));
        return longer;
    }

    private static List<Cascade.El> tile(String tiles) {
        return with(with(COLUMN, tiles), SPRINT);
    }

    @Test
    @DisplayName("le schede hanno una misura fissa: 134 punti, 128 con passi e sonno")
    void theTilesHaveAFixedSize() throws IOException {
        Cascade css = Cascade.app();
        for (Context where : List.of(Context.PHONE, Context.PHONE_WITHOUT_SCRIPT)) {
            assertThat(Cascade.px(css.winner(tile("div.tiles"), "min-height", where))).isEqualTo(134);
            assertThat(Cascade.px(css.winner(tile("div.tiles.tiles-with-pair"), "min-height", where)))
                    .as("con passi e sonno si abbassa").isEqualTo(128);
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
                .as("la cifra sul bordo alto, «nostra stima» sul basso").isEqualTo("space-between");
        assertThat(css.winner(figure, "font-size", Context.PHONE).value()).as("le cifre seguono la riga").contains("cqw");
    }
}
