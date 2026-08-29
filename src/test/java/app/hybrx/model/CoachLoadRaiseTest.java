package app.hybrx.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Applying, confirming and declining the coach's suggested load increase on one exercise.
 *
 * <p>What the tracker leans on: the badge follows {@link WorkoutExerciseLog#wasRaisedByCoach()}, the
 * prompt follows {@link WorkoutExerciseLog#isRaisePending()}, and a decline must put every set back
 * exactly where it was so a rejected suggestion leaves no trace.
 */
class CoachLoadRaiseTest {

    private WorkoutExerciseLog exerciseAt(String load) {
        WorkoutSession session = new WorkoutSession(UUID.randomUUID(), UUID.randomUUID(), null, "S");
        WorkoutExerciseLog exercise =
                session.addExercise(UUID.randomUUID(), UUID.randomUUID(), "Panca piana");
        exercise.addSet(UUID.randomUUID(), "8", new BigDecimal(load), (short) 90);
        exercise.addSet(UUID.randomUUID(), "8", new BigDecimal(load), (short) 90);
        return exercise;
    }

    @Test
    @DisplayName("suggesting a raise lifts every set and marks the exercise pending")
    void raiseLiftsEverySet() {
        WorkoutExerciseLog exercise = exerciseAt("50");
        exercise.suggestRaise(new BigDecimal("2.5"));

        assertThat(exercise.wasRaisedByCoach()).isTrue();
        assertThat(exercise.isRaisePending()).isTrue();
        assertThat(exercise.getSets())
                .allSatisfy(set -> assertThat(set.getPlannedWeightKg()).isEqualByComparingTo("52.5"));
        assertThat(exercise.getSets())
                .allSatisfy(set -> assertThat(set.getWeightKg()).isEqualByComparingTo("52.5"));
    }

    @Test
    @DisplayName("confirming keeps the heavier load and clears only the prompt")
    void confirmKeepsTheLoad() {
        WorkoutExerciseLog exercise = exerciseAt("50");
        exercise.suggestRaise(new BigDecimal("2.5"));
        exercise.confirmRaise();

        assertThat(exercise.wasRaisedByCoach()).isTrue();     // badge stays
        assertThat(exercise.isRaisePending()).isFalse();      // prompt gone
        assertThat(exercise.getSets().get(0).getPlannedWeightKg()).isEqualByComparingTo("52.5");
    }

    @Test
    @DisplayName("declining puts every set back and erases the raise")
    void declineRevertsEverything() {
        WorkoutExerciseLog exercise = exerciseAt("50");
        exercise.suggestRaise(new BigDecimal("2.5"));
        exercise.declineRaise();

        assertThat(exercise.wasRaisedByCoach()).isFalse();
        assertThat(exercise.isRaisePending()).isFalse();
        assertThat(exercise.getSets())
                .allSatisfy(set -> assertThat(set.getPlannedWeightKg()).isEqualByComparingTo("50"));
        assertThat(exercise.getSets())
                .allSatisfy(set -> assertThat(set.getWeightKg()).isEqualByComparingTo("50"));
    }

    @Test
    @DisplayName("a null or zero step does nothing")
    void noStepNoRaise() {
        WorkoutExerciseLog exercise = exerciseAt("50");
        exercise.suggestRaise(null);
        exercise.suggestRaise(BigDecimal.ZERO);

        assertThat(exercise.wasRaisedByCoach()).isFalse();
        assertThat(exercise.getSets().get(0).getPlannedWeightKg()).isEqualByComparingTo("50");
    }
}
