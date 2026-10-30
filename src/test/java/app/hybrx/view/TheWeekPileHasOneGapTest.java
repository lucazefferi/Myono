package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La settimana della home è una pila di tessere distanziate dal gap della pila, 16 punti, e da nient'altro (Luca, 30/10,
 * con le due distanze cerchiate sopra e sotto «Ripianifica la settimana»: «Queste spaziature non hanno senso»). Misurate a
 * 390: 48 punti fra i giorni e il comando - il gap, il gap ancora attorno al contenitore vuoto dei giorni aperti, e il
 * margine del comando - e 32 fra il comando e la gara, il gap più il margine dell'elenco delle date.
 */
class TheWeekPileHasOneGapTest {

    private static final String[] PILE = {"html", "body", "main.app-shell", "section.card.next-workout"};

    private static List<Cascade.El> in(String... tail) {
        String[] specs = java.util.Arrays.copyOf(PILE, PILE.length + tail.length);
        System.arraycopy(tail, 0, specs, PILE.length, tail.length);
        return Cascade.chain(specs);
    }

    private static String value(Cascade css, List<Cascade.El> chain, String property) {
        return css.winner(chain, property, Cascade.Context.PHONE).value();
    }

    @Test
    @DisplayName("fra le tessere solo il gap: nessun margine sopra la frase, il comando e l'elenco della gara")
    void onlyTheGap() throws IOException {
        Cascade css = Cascade.app();

        assertThat(value(css, in(), "gap")).isEqualTo("16px");
        assertThat(value(css, in("a.btn.btn-secondary.week-replan"), "margin")).isEqualTo("0");
        assertThat(value(css, in("p.week-verdict.verdict-nothing_planned"), "margin")).isEqualTo("0");
        assertThat(value(css, in("div.week-dates.week-dates-many", "ul.record-list"), "margin-top")).isEqualTo("0");
    }

    @Test
    @DisplayName("il contenitore dei giorni aperti non è una tessera: chiuso, non prende un gap per niente")
    void theClosedDaysTakeNoGap() throws IOException {
        assertThat(value(Cascade.app(), in("div.week-plans"), "display")).isEqualTo("contents");
    }
}
