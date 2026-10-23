package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.view.Cascade.Context;
import app.hybrx.view.Cascade.El;
import app.hybrx.view.Cascade.Winner;

/**
 * La linea del grafico di ogni numero del telefono ha il suo colore (23/10: «Calorie linea grafici arancione, passi
 * verde, sonno blu»), fisso in ogni tavolozza. Chiesto alla cascata: una regola scritta dopo che rimette l'accento sulla
 * linea va rossa. Il tono più scuro del tema chiaro si guarda nel browser.
 */
class EachPhoneFigureHasItsLineColourTest {

    private static List<El> in(String figure, String element) {
        return Cascade.chain("html", "body", "main.app-shell.phone-history.is-" + figure, "section.card.phone-trend",
                "svg.trend-chart", element);
    }

    private static String value(Cascade css, List<El> chain, String property) {
        Winner winner = css.winner(chain, property, Context.PHONE);
        return winner == null ? null : winner.value();
    }

    @Test
    @DisplayName("calorie arancione, passi verde, sonno blu: la linea, i pallini e l'ultimo pieno")
    void eachFigureHasItsColour() throws IOException {
        Cascade css = Cascade.app();
        Map<String, String> colours = Map.of("calorie", "#ff8a1c", "passi", "#2fd170", "sonno", "#4fa8ff");
        colours.forEach((figure, colour) -> {
            List<El> main = Cascade.chain("html", "body", "main.app-shell.phone-history.is-" + figure);
            assertThat(value(css, main, "--phone-line")).as(figure).isEqualTo(colour);
            assertThat(value(css, in(figure, "path.trend-line"), "stroke")).as(figure).isEqualTo("var(--phone-line)");
            assertThat(value(css, in(figure, "circle.trend-dot"), "stroke")).as(figure).isEqualTo("var(--phone-line)");
            assertThat(value(css, in(figure, "circle.trend-dot.is-last"), "fill")).as(figure)
                    .isEqualTo("var(--phone-line)");
        });
    }
}
