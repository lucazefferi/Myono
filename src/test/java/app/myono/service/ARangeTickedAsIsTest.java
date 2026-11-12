package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.WorkoutExerciseLog;
import app.myono.model.WorkoutSession;
import app.myono.model.WorkoutSetLog;

/**
 * Una serie «8-10» spuntata senza toccarla vale otto, dappertutto.
 *
 * <p><b>Scan S-074.</b> Il campo nasce con il testo della scheda. La progressione ci leggeva dieci -
 * il più alto - e saliva senza che la cima fosse stata chiusa; tonnellaggio e calorie ci leggevano
 * zero, perché non era un numero. Otto è quello che di sicuro è stato fatto.
 */
class ARangeTickedAsIsTest {

    private static WorkoutExerciseLog squatWith(String... repsDone) {
        WorkoutSession session = new WorkoutSession(UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), "Gambe");
        WorkoutExerciseLog squat = session.addExercise(UUID.randomUUID(), UUID.randomUUID(), "Squat");
        for (String reps : repsDone) {
            WorkoutSetLog set = squat.addSet(UUID.randomUUID(), "8-10", new BigDecimal("80"), (short) 120);
            set.update(reps, new BigDecimal("80"), (short) 120);
            set.toggle();
        }
        return squat;
    }

    @Test
    @DisplayName("la progressione non sale su una forbice spuntata così com'è")
    void theRangeDoesNotClimb() {
        assertThat(WorkoutSessionService.tutteLeRipetizioniChiuse(squatWith("8-10", "8-10", "8-10")))
                .isFalse();
        assertThat(WorkoutSessionService.tutteLeRipetizioniChiuse(squatWith("10", "10", "10")))
                .as("con la cima chiusa davvero sale")
                .isTrue();
    }

    @Test
    @DisplayName("tonnellaggio e calorie contano il più basso della forbice, non zero")
    void theRangeCountsItsLowerBound() {
        assertThat(WorkoutEnergyEstimate.countedReps("8-10")).isEqualTo(8);
        assertThat(WorkoutEnergyEstimate.countedReps("12")).isEqualTo(12);
        assertThat(WorkoutEnergyEstimate.countedReps("max")).isNull();
    }
}
