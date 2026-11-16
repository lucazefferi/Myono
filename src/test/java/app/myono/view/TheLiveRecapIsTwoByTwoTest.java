package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.view.Cascade.Context;
import app.myono.view.Cascade.El;

/**
 * <b>«Cosa hai fatto» è una griglia due per due</b> (16/11, Luca, sulle catture della carta con le calorie: Distanza ·
 * Velocità o Passo, Pause · Calorie). Era a tre colonne dal 10/10, e con la quarta casella le calorie restavano da sole
 * su una seconda riga. Chiesto alla cascata, nei due stili e alle due larghezze: una regola scritta dopo con un altro
 * selettore la riporterebbe a tre senza che una prova che cerca il testo se ne accorga.
 */
class TheLiveRecapIsTwoByTwoTest {

    private static List<El> grid(String style) {
        return Cascade.chain("html[data-style=" + style + "]", "body", "main.app-shell", "section.card.live-recap",
                "div.metric-grid.live-recap-figures");
    }

    @Test
    @DisplayName("la griglia di «Cosa hai fatto» ha due colonne, in Bento e in Galassia")
    void theRecapHasTwoColumns() throws IOException {
        Cascade css = Cascade.app();
        for (String style : new String[] {"bento", "galassia"}) {
            assertThat(css.winner(grid(style), "grid-template-columns", Context.PHONE).value())
                    .as("in %s", style).isEqualTo("repeat(2, minmax(0, 1fr))");
        }
    }
}
