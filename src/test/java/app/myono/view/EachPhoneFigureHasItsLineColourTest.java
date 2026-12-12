package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.view.Cascade.Context;
import app.myono.view.Cascade.El;
import app.myono.view.Cascade.Winner;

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
    @DisplayName("calorie arancione, passi verde, sonno blu, battito rosso, HRV viola: la linea, i pallini e l'ultimo pieno")
    void eachFigureHasItsColour() throws IOException {
        Cascade css = Cascade.app();
        Map<String, String> colours = Map.of("calorie", "#ff8a1c", "passi", "#2fd170", "sonno", "#4fa8ff",
                "battito", "#ff4d5e", "hrv", "#b07cff");
        colours.forEach((figure, colour) -> {
            List<El> main = Cascade.chain("html", "body", "main.app-shell.phone-history.is-" + figure);
            assertThat(value(css, main, "--phone-line")).as(figure).isEqualTo(colour);
            assertThat(value(css, in(figure, "path.trend-line"), "stroke")).as(figure).isEqualTo("var(--phone-line)");
            assertThat(value(css, in(figure, "circle.trend-dot"), "stroke")).as(figure).isEqualTo("var(--phone-line)");
            assertThat(value(css, in(figure, "circle.trend-dot.is-last"), "fill")).as(figure)
                    .isEqualTo("var(--phone-line)");
        });
    }

    /**
     * La curva di un esame delle analisi, nel colore di dettaglio della tavolozza (26/10, Luca: «Le linee dei grafici delle
     * analisi devono essere color dettaglio»): era l'accento. La linea e i pallini; un valore fuori resta nell'avviso.
     */
    @Test
    @DisplayName("analisi: la linea e i pallini nel colore di dettaglio, un valore fuori nell'avviso")
    void anExamIsDrawnInTheDetailColour() throws IOException {
        Cascade css = Cascade.app();
        List<El> card = Cascade.chain("html", "body", "main.app-shell.labs-page", "section.card.phone-trend.lab-trend");
        assertThat(value(css, card, "--phone-line")).isEqualTo("var(--accent-2-text)");
        List<El> chart = Cascade.chain("html", "body", "main.app-shell.labs-page", "section.card.phone-trend.lab-trend",
                "svg.trend-chart.lab-chart");
        java.util.function.Function<String, List<El>> in = element -> {
            List<El> chain = new java.util.ArrayList<>(chart);
            chain.addAll(Cascade.chain(element));
            return chain;
        };
        assertThat(value(css, in.apply("path.trend-line"), "stroke")).isEqualTo("var(--phone-line)");
        assertThat(value(css, in.apply("circle.trend-dot"), "stroke")).isEqualTo("var(--phone-line)");
        assertThat(value(css, in.apply("circle.trend-dot.is-last"), "fill")).isEqualTo("var(--phone-line)");
        assertThat(value(css, in.apply("circle.trend-dot.is-out"), "fill")).isEqualTo("var(--warn)");
    }

    /**
     * Admin «Costi» borrows the phone-trend card, whose line reads --phone-line: without its own value the stroke resolved
     * to nothing and the cost line was gone, with a black dot at the end (12/12, Luca: «La scheda dei costi non mostra
     * grafico costi»).
     */
    @Test
    @DisplayName("costi: la linea della spesa nell'accento, non senza colore")
    void theCostLineHasItsColour() throws IOException {
        Cascade css = Cascade.app();
        List<El> card = Cascade.chain("html", "body", "main.app-shell.admin-costs", "section.card.phone-trend.cost-trend");
        assertThat(value(css, card, "--phone-line")).isEqualTo("var(--accent)");
        List<El> line = new java.util.ArrayList<>(card);
        line.addAll(Cascade.chain("svg.trend-chart.cost-chart", "path.trend-line"));
        assertThat(value(css, line, "stroke")).isEqualTo("var(--phone-line)");
    }
}
