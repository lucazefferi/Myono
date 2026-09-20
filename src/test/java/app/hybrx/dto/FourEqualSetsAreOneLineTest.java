package app.hybrx.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Quattro serie identiche si leggono come una riga sola.
 *
 * <p>La scheda in lettura mostrava i numeri di ogni serie in fila: <i>"1 8 90s 2 8 90s 3 8 90s 4 8
 * 90s"</i> — quattro volte le stesse tre cifre, nessuna delle quali diceva di essere ripetizioni,
 * carico o recupero. Adesso, quando ripetizioni e carico sono uguali su tutte — che è la forma
 * normale di una scheda — resta una riga con davanti il moltiplicatore.
 *
 * <p>La regola vive qui e non in due {@code th:if} incrociati dentro al template: è la stessa
 * domanda che si fanno già {@code describeSets} e {@code uniformRestSeconds}, e la terza copia
 * sarebbe quella che un giorno risponde diverso.
 */
class FourEqualSetsAreOneLineTest {

    private static PlanSetView set(int position, String reps, String weight, Integer rest) {
        return new PlanSetView(UUID.randomUUID(), (short) position, reps,
                weight == null ? null : new BigDecimal(weight),
                rest == null ? null : rest.shortValue());
    }

    private static PlanExerciseView exercise(PlanSetView... sets) {
        return new PlanExerciseView(UUID.randomUUID(), "Panca piana", null, List.of(sets));
    }

    @Test
    @DisplayName("stesse ripetizioni e stesso carico: una riga sola")
    void identicalSetsCollapse() {
        PlanExerciseView exercise = exercise(
                set(1, "8", "60", 90), set(2, "8", "60", 90),
                set(3, "8", "60", 90), set(4, "8", "60", 90));

        assertThat(exercise.hasUniformSets()).isTrue();
        assertThat(exercise.uniformWeightKg()).isEqualByComparingTo("60");
        assertThat(exercise.uniformRestSeconds()).isEqualTo((short) 90);
    }

    /**
     * 60 e 60.0 sono lo stesso carico e due {@code BigDecimal} diversi. Con {@code equals} la
     * colonna che dovrebbe collassare resterebbe aperta per una cifra decimale che nessuno ha
     * scritto — e la colonna viene dal database, dove il tipo è {@code NUMERIC(6,2)}.
     */
    @Test
    @DisplayName("60 e 60.0 sono lo stesso carico")
    void scaleDoesNotSplitTheLoad() {
        PlanExerciseView exercise = exercise(
                set(1, "8", "60", 90), set(2, "8", "60.00", 90));

        assertThat(exercise.hasUniformSets()).isTrue();
        assertThat(exercise.uniformWeightKg()).isEqualByComparingTo("60");
    }

    @Test
    @DisplayName("il corpo libero e' uniforme: non e' un carico mancante, e' un carico che non c'e'")
    void bodyweightIsUniform() {
        PlanExerciseView exercise = exercise(
                set(1, "12", null, 60), set(2, "12", null, 60), set(3, "12", null, 60));

        assertThat(exercise.hasUniformSets()).isTrue();
        assertThat(exercise.uniformWeightKg())
                .as("non c'e' nessun carico da stampare: la colonna dira' «corpo libero»")
                .isNull();
    }

    @Test
    @DisplayName("una piramide non si collassa: li' c'e' davvero qualcosa da leggere riga per riga")
    void aPyramidStaysOpen() {
        PlanExerciseView exercise = exercise(
                set(1, "12", "40", 60), set(2, "10", "50", 75), set(3, "8", "60", 90));

        assertThat(exercise.hasUniformSets()).isFalse();
        assertThat(exercise.uniformWeightKg()).isNull();
        assertThat(exercise.uniformRestSeconds())
                .as("recuperi diversi: la pastiglia accanto al titolo sparisce e torna la colonna")
                .isNull();
    }

    /** Ripetizioni uguali ma carichi che salgono: la tabella si apre, perché il carico cambia. */
    @Test
    @DisplayName("stesse ripetizioni ma carichi diversi restano righe")
    void risingLoadsStayOpen() {
        PlanExerciseView exercise = exercise(
                set(1, "8", "50", 90), set(2, "8", "55", 90), set(3, "8", "60", 90));

        assertThat(exercise.hasUniformSets()).isFalse();
        assertThat(exercise.uniformRestSeconds())
                .as("il recupero pero' e' lo stesso, e resta nella pastiglia")
                .isEqualTo((short) 90);
    }

    @Test
    @DisplayName("un esercizio senza serie non collassa niente")
    void noSetsAtAll() {
        PlanExerciseView exercise = new PlanExerciseView(
                UUID.randomUUID(), "Panca piana", null, List.of());

        assertThat(exercise.hasUniformSets()).isFalse();
        assertThat(exercise.uniformWeightKg()).isNull();
    }
}
