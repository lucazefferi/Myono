package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La forma di un id di RepDB ({@link ExerciseCatalog#REPDB_ID}), riscritta il 25/11 perché SpotBugs rifiutava quella di prima
 * (REDOS): la stessa regola, provata su ogni forma che deve passare e su ogni forma che deve restare fuori.
 */
class ARepdbIdHasItsShapeTest {

    @Test
    @DisplayName("parole minuscole unite da un trattino: sì; trattini in testa, in coda o doppi, maiuscole e spazi: no")
    void theShape() {
        for (String fine : new String[] {"kettlebell-squat", "l-sit", "wall-sit", "double-kettlebell-dead-split-snatch",
                "a", "ring-l-sit", "plyo-push-up"}) {
            assertThat(ExerciseCatalog.REPDB_ID.matcher(fine).matches()).as(fine).isTrue();
        }
        for (String wrong : new String[] {"", "-a", "a-", "a--b", "Kettlebell", "a b", "a_b", "../a", "a".repeat(81)}) {
            assertThat(ExerciseCatalog.REPDB_ID.matcher(wrong).matches()).as(wrong).isFalse();
        }
    }
}
