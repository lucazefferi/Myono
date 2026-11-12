package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La gara sotto la settimana della home: la penna e la X, a destra, sullo stesso filo e alte meta' della carta ciascuna (Luca,
 * 30/10, cerchiate: «le due icone di modifica e cancellazione che sono disallineate»). La penna si misurava dal collegamento,
 * con il suo bordo, e la X dalla riga, alte 36 fisse: misurate a 390, la penna quattro punti a sinistra della X, e con «+
 * un'altra» sotto - la carta alta 100 - tutte e due sedici punti sopra il fondo. Ora tutte e due si misurano dalla riga.
 */
class TheRaceTilesLineUpTest {

    private static final String[] RACE = {"html", "body", "main.app-shell", "section.card.next-workout", "div.week-dates",
            "ul.record-list", "li.record-tile.event-row.event-row-race"};

    private static List<Cascade.El> chain(String... tail) {
        String[] specs = java.util.Arrays.copyOf(RACE, RACE.length + tail.length);
        System.arraycopy(tail, 0, specs, RACE.length, tail.length);
        return Cascade.chain(specs);
    }

    private static String value(Cascade css, List<Cascade.El> chain, String property) {
        return css.winner(chain, property, Cascade.Context.PHONE).value();
    }

    @Test
    @DisplayName("penna e X si misurano dalla riga, a destra, alte meta' della carta: la penna in alto, la X in fondo")
    void bothFromTheRow() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> link = chain("a.record-open");
        List<Cascade.El> pen = chain("a.record-open", "span.record-head", "span.record-sub", "span.event-row-end.event-row-edit");
        List<Cascade.El> x = chain("form.record-erase");

        assertThat(value(css, link, "position")).as("il collegamento non e' il riferimento della penna").isEqualTo("static");
        assertThat(value(css, pen, "position")).isEqualTo("absolute");
        assertThat(value(css, x, "position")).isEqualTo("absolute");
        assertThat(value(css, pen, "right")).isEqualTo(value(css, x, "right")).isEqualTo("0");
        assertThat(value(css, pen, "width")).isEqualTo(value(css, x, "width"));
        assertThat(value(css, pen, "height")).isEqualTo(value(css, x, "height")).isEqualTo("calc((100% - 12px) / 2)");
        assertThat(value(css, pen, "top")).isEqualTo("0");
        assertThat(value(css, x, "bottom")).isEqualTo("0");
        assertThat(value(css, x, "top")).isEqualTo("auto");
    }
}
