package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Le linee dell'anteprima sono uguali, tranne quelle che si incrociano</b> (07/11, Luca, con l'anteprima di
 * «Riorganizza»: mercoledì → sabato in chiaro e pieno, sabato → domenica in azzurro e tratteggiato, due linee che non si
 * toccavano: <i>«Quando le linee non si intersecano devono essere uguali, solo quelle che incrociano cambiano colore e
 * pattern»</i>). Fino ad allora ogni spostamento prendeva il suo aspetto in ordine, che le linee si incrociassero o no.
 */
class OnlyCrossingLinesLookDifferentTest {

    @Test
    @DisplayName("due linee che non si toccano: lo stesso aspetto, quello di base")
    void apartTheyLookTheSame() {
        // Mercoledì → sabato, sabato → domenica: la cattura di Luca.
        assertThat(AdaptedWeek.looksFor(List.of(new int[] {2, 5}, new int[] {5, 6}))).containsExactly("c0", "c0");
        // Lunedì → martedì, venerdì → domenica.
        assertThat(AdaptedWeek.looksFor(List.of(new int[] {0, 1}, new int[] {4, 6}))).containsExactly("c0", "c0");
    }

    @Test
    @DisplayName("due linee che si incrociano: un aspetto ciascuna, diverso da quello di base e fra loro")
    void crossingTheyDiffer() {
        // Lunedì → giovedì e mercoledì → martedì si incrociano; venerdì → sabato no.
        List<String> looks = AdaptedWeek.looksFor(List.of(new int[] {0, 3}, new int[] {2, 1}, new int[] {4, 5}));
        assertThat(looks.get(0)).isNotEqualTo("c0");
        assertThat(looks.get(1)).isNotEqualTo("c0").isNotEqualTo(looks.get(0));
        assertThat(looks.get(2)).as("quella che non incrocia nessuno").isEqualTo("c0");
    }

    @Test
    @DisplayName("tre linee che si incrociano tutte: tre aspetti diversi")
    void threeCrossing() {
        List<String> looks = AdaptedWeek.looksFor(List.of(new int[] {0, 6}, new int[] {3, 3}, new int[] {6, 0}));
        assertThat(looks).doesNotHaveDuplicates().doesNotContain("c0");
    }
}
