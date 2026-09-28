package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.hybrx.view.Cascade.Context;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * «Bruciate in allenamento» ha l'altezza della sua gemella, e quando «Questa settimana» e' aperta la scheda
 * restava mezza vuota (Luca, 28/09: <i>«riempi meglio questa card non vedi che e' mezza vuota? Aumenta
 * dimensioni font e cerchio per riempirla bene»</i>). La riga dell'anello prende quello che resta e anello e
 * cifre crescono con lei: senza il flex che la fa crescere il resto non ha spazio da misurare.
 */
class TheCaloriesTileFillsItselfTest {

    private static final List<Cascade.El> TILE = Cascade.chain("html", "body", "main.app-shell", "section.card",
            "div.condition-numbers", "div.tiles", "div.tile.tile-wide.tile-photo.tile-photo-sprint");

    private static List<Cascade.El> with(List<Cascade.El> chain, String spec) {
        List<Cascade.El> longer = new java.util.ArrayList<>(chain);
        longer.add(Cascade.El.of(spec));
        return longer;
    }

    @Test
    @DisplayName("la scheda e' una colonna e la riga dell'anello prende lo spazio che avanza, con un minimo")
    void theRowTakesWhatIsLeft() throws IOException {
        Cascade css = Cascade.app();
        for (Context where : List.of(Context.PHONE, Context.PHONE_WITHOUT_SCRIPT)) {
            assertThat(css.winner(TILE, "display", where).value()).isEqualTo("flex");
            assertThat(css.winner(TILE, "flex-direction", where).value()).isEqualTo("column");
            List<Cascade.El> row = with(TILE, "span.kcal-row");
            assertThat(css.winner(row, "flex-grow", where).value()).isEqualTo("1");
            assertThat(Cascade.px(css.winner(row, "min-height", where))).isEqualTo(46);
        }
    }

    @Test
    @DisplayName("l'anello e le cifre crescono con la riga: misure in unita' del contenitore, non fisse")
    void theSizesFollowTheRow() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> ring = with(with(TILE, "span.kcal-row"), "svg.kcal-ring");
        List<Cascade.El> figure = with(with(with(with(TILE, "span.kcal-row"), "span.kcal-legend"),
                "span.kcal-line.kcal-active"), "b");
        assertThat(css.winner(ring, "width", Context.PHONE).value()).contains("cqh").contains("cqw");
        assertThat(css.winner(figure, "font-size", Context.PHONE).value()).contains("cqw");
    }
}
