package app.myono.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The workout aggregate: what was planned, snapshotted once, next to what actually happened.
 *
 * <p>Same isolation reasoning as {@code TrainingPlanTest}: exercise logs and set logs have no
 * repository of their own and are only ever reached through the session, loaded by
 * {@code (id, userId)}, so the tests that matter most are the ones proving an id from somebody
 * else's workout finds nothing.
 */
class WorkoutSessionTest {

    private static final UUID OWNER = UUID.randomUUID();

    private WorkoutSession session;

    @BeforeEach
    void setUp() {
        session = new WorkoutSession(UUID.randomUUID(), OWNER, UUID.randomUUID(), "Push Day");
    }

    private static BigDecimal kg(String value) {
        return new BigDecimal(value);
    }

    @Test
    @DisplayName("a freshly logged set starts identical to what was planned")
    void loggedSetStartsAsPlanned() {
        WorkoutExerciseLog bench = session.addExercise(UUID.randomUUID(), UUID.randomUUID(), "Panca piana");
        WorkoutSetLog set = bench.addSet(UUID.randomUUID(), "8", kg("40"), (short) 90);

        assertThat(set.getReps()).isEqualTo(set.getPlannedReps()).isEqualTo("8");
        assertThat(set.getWeightKg()).isEqualByComparingTo(set.getPlannedWeightKg()).isEqualByComparingTo(kg("40"));
        assertThat(set.getRestSeconds()).isEqualTo(set.getPlannedRestSeconds()).isEqualTo((short) 90);
        assertThat(set.isDeviated()).isFalse();
    }

    @Test
    @DisplayName("changing a logged weight marks the set as deviated, and the exercise with it")
    void updatingRevealsDeviation() {
        WorkoutExerciseLog bench = session.addExercise(UUID.randomUUID(), UUID.randomUUID(), "Panca piana");
        WorkoutSetLog set = bench.addSet(UUID.randomUUID(), "8", kg("40"), (short) 90);

        set.update("8", kg("42.5"), (short) 90);

        assertThat(set.isDeviated()).isTrue();
        assertThat(bench.hasDeviation()).isTrue();
        // The plan is untouched: only what happened changed.
        assertThat(set.getPlannedWeightKg()).isEqualByComparingTo(kg("40"));
    }

    @Test
    @DisplayName("10.0 and 10.00 are the same weight, not a deviation")
    void weightComparisonIgnoresScale() {
        WorkoutExerciseLog bench = session.addExercise(UUID.randomUUID(), UUID.randomUUID(), "Panca piana");
        WorkoutSetLog set = bench.addSet(UUID.randomUUID(), "8", kg("10.0"), (short) 90);

        set.update("8", kg("10.00"), (short) 90);

        assertThat(set.isDeviated()).isFalse();
    }

    @Test
    @DisplayName("ten repetitions of «10-15» and 100 seconds of «90-120» are the plan followed (29/12)")
    void insideTheRangeIsThePlan() {
        WorkoutSetLog set = session.addExercise(UUID.randomUUID(), UUID.randomUUID(), "Curl alla macchina")
                .addSet(UUID.randomUUID(), "10-15", kg("20"), (short) 90);
        set.planUpTo((short) 120);

        set.update("10", kg("20"), (short) 100);
        assertThat(set.isDeviated()).isFalse();
        set.update("9", kg("20"), (short) 100);
        assertThat(set.isDeviated()).isTrue();
        set.update("15", kg("20"), (short) 121);
        assertThat(set.isDeviated()).isTrue();
    }

    @Test
    @DisplayName("toggling a completed set is reversible")
    void togglingIsReversible() {
        WorkoutExerciseLog bench = session.addExercise(UUID.randomUUID(), UUID.randomUUID(), "Panca piana");
        WorkoutSetLog set = bench.addSet(UUID.randomUUID(), "8", kg("40"), (short) 90);

        set.toggle();
        assertThat(set.isCompleted()).isTrue();
        assertThat(session.completedSets()).isEqualTo(1);

        set.toggle();
        assertThat(set.isCompleted()).isFalse();
        assertThat(session.completedSets()).isZero();
    }

    @Test
    @DisplayName("finishing is idempotent: pressing it twice does not move the clock")
    void finishingIsIdempotent() {
        session.finish();
        var first = session.getFinishedAt();

        session.finish();

        assertThat(session.getFinishedAt()).isEqualTo(first);
        assertThat(session.isFinished()).isTrue();
    }

    @Test
    @DisplayName("an exercise from another session cannot be found")
    void foreignExerciseIsInvisible() {
        session.addExercise(UUID.randomUUID(), UUID.randomUUID(), "Panca piana");
        WorkoutSession other = new WorkoutSession(UUID.randomUUID(), UUID.randomUUID(), null, "Theirs");
        UUID theirs = UUID.randomUUID();
        other.addExercise(theirs, UUID.randomUUID(), "Their exercise");

        assertThat(session.exercise(theirs)).isEmpty();
        assertThat(session.getExercises()).hasSize(1);
        assertThat(other.getExercises()).hasSize(1);
    }

    @Test
    @DisplayName("a set from another exercise cannot be found")
    void foreignSetIsInvisible() {
        WorkoutExerciseLog bench = session.addExercise(UUID.randomUUID(), UUID.randomUUID(), "Panca piana");
        WorkoutExerciseLog press = session.addExercise(UUID.randomUUID(), UUID.randomUUID(), "Military press");
        UUID pressSetId = UUID.randomUUID();
        press.addSet(pressSetId, "10", kg("20"), (short) 60);

        assertThat(bench.set(pressSetId)).isEmpty();
    }

    @Test
    @DisplayName("how many exercises deviated counts exercises, not sets")
    void deviatedExerciseCountCountsExercisesOnce() {
        WorkoutExerciseLog bench = session.addExercise(UUID.randomUUID(), UUID.randomUUID(), "Panca piana");
        bench.addSet(UUID.randomUUID(), "8", kg("40"), (short) 90).update("8", kg("42.5"), (short) 90);
        bench.addSet(UUID.randomUUID(), "8", kg("40"), (short) 90).update("6", kg("45"), (short) 90);
        session.addExercise(UUID.randomUUID(), UUID.randomUUID(), "Military press")
                .addSet(UUID.randomUUID(), "10", kg("20"), (short) 60);

        assertThat(session.deviatedExerciseCount()).isEqualTo(1);
    }
}
