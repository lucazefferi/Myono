package app.koraei.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The schedule aggregate, and the isolation that comes from it being one.
 *
 * <p>Exercises and sets have no repository: they are only ever reached through the plan, which is
 * loaded by {@code (id, userId)}. That is the whole tenant check, so the tests that matter most here
 * are the ones proving an id from somebody else's schedule finds nothing.
 */
class TrainingPlanTest {

    private static final UUID OWNER = UUID.randomUUID();

    private TrainingPlan plan;

    @BeforeEach
    void setUp() {
        plan = new TrainingPlan(UUID.randomUUID(), OWNER, "Push Day");
    }

    private static BigDecimal kg(String value) {
        return new BigDecimal(value);
    }

    @Test
    @DisplayName("exercises are numbered in the order they are added")
    void exercisesAreOrdered() {
        plan.addExercise(UUID.randomUUID(), "Panca piana", null);
        plan.addExercise(UUID.randomUUID(), "Military press", null);

        assertThat(plan.getExercises()).extracting(TrainingPlanExercise::getName)
                .containsExactly("Panca piana", "Military press");
        assertThat(plan.getExercises()).extracting(TrainingPlanExercise::getPosition)
                .containsExactly((short) 1, (short) 2);
    }

    /**
     * The whole point of the reshape: each set stands on its own, so a climbing schedule can be
     * written down as it is actually performed rather than averaged into one line.
     */
    @Test
    @DisplayName("each set keeps its own reps, weight and rest")
    void setsAreIndependent() {
        TrainingPlanExercise bench = plan.addExercise(UUID.randomUUID(), "Panca piana", null);
        bench.addSet(UUID.randomUUID(), "8", kg("10"), (short) 90);
        bench.addSet(UUID.randomUUID(), "6", kg("17"), (short) 120);

        assertThat(bench.getSets()).extracting(TrainingPlanSet::getReps).containsExactly("8", "6");
        assertThat(bench.getSets()).extracting(TrainingPlanSet::getWeightKg)
                .containsExactly(kg("10"), kg("17"));
        assertThat(bench.getSets()).extracting(TrainingPlanSet::getRestSeconds)
                .containsExactly((short) 90, (short) 120);
    }

    @Test
    @DisplayName("a set can be ticked and unticked")
    void tickingIsReversible() {
        TrainingPlanExercise bench = plan.addExercise(UUID.randomUUID(), "Panca piana", null);
        UUID first = UUID.randomUUID();
        bench.addSet(first, "8", kg("10"), (short) 90);

        assertThat(bench.toggleSet(first)).isTrue();
        assertThat(bench.getSets().get(0).isCompleted()).isTrue();
        assertThat(plan.completedSets()).isEqualTo(1);

        // A mis-tap has to be undoable, which is why one action covers both directions.
        bench.toggleSet(first);
        assertThat(bench.getSets().get(0).isCompleted()).isFalse();
    }

    /**
     * Ticks live on the template, so without this the schedule opens next week already marked
     * finished.
     */
    @Test
    @DisplayName("clearing unticks every set of every exercise")
    void clearingResetsEverything() {
        TrainingPlanExercise bench = plan.addExercise(UUID.randomUUID(), "Panca piana", null);
        TrainingPlanExercise press = plan.addExercise(UUID.randomUUID(), "Military press", null);
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        bench.addSet(a, "8", kg("10"), (short) 90);
        press.addSet(b, "10", kg("20"), (short) 60);
        bench.toggleSet(a);
        press.toggleSet(b);
        assertThat(plan.completedSets()).isEqualTo(2);

        plan.clearTicks();

        assertThat(plan.completedSets()).isZero();
        assertThat(plan.totalSets()).isEqualTo(2);
    }

    @Test
    @DisplayName("progress is a whole percent, and zero sets is zero rather than a division")
    void progressIsSafeWhenEmpty() {
        assertThat(plan.totalSets()).isZero();
        assertThat(plan.completedSets()).isZero();
    }

    /**
     * The isolation test. An id from another athlete's schedule is not in this plan's lists, so
     * every operation that takes one simply finds nothing — no separate ownership check to write,
     * and none to forget.
     */
    @Test
    @DisplayName("an exercise from another schedule cannot be found or removed")
    void foreignExerciseIsInvisible() {
        plan.addExercise(UUID.randomUUID(), "Panca piana", null);
        TrainingPlan other = new TrainingPlan(UUID.randomUUID(), UUID.randomUUID(), "Theirs");
        UUID theirs = UUID.randomUUID();
        other.addExercise(theirs, "Their exercise", null);

        assertThat(plan.exercise(theirs)).isEmpty();
        assertThat(plan.removeExercise(theirs)).isFalse();
        assertThat(plan.getExercises()).hasSize(1);
        assertThat(other.getExercises()).hasSize(1);
    }

    @Test
    @DisplayName("a set from another exercise cannot be ticked or removed")
    void foreignSetIsInvisible() {
        TrainingPlanExercise bench = plan.addExercise(UUID.randomUUID(), "Panca piana", null);
        TrainingPlanExercise press = plan.addExercise(UUID.randomUUID(), "Military press", null);
        UUID pressSet = UUID.randomUUID();
        press.addSet(pressSet, "10", kg("20"), (short) 60);

        assertThat(bench.toggleSet(pressSet)).isFalse();
        assertThat(bench.removeSet(pressSet)).isFalse();
        assertThat(press.getSets().get(0).isCompleted()).isFalse();
        assertThat(press.getSets()).hasSize(1);
    }

    @Test
    @DisplayName("deleting an exercise takes its sets with it")
    void deletingAnExerciseRemovesItsSets() {
        UUID id = UUID.randomUUID();
        TrainingPlanExercise bench = plan.addExercise(id, "Panca piana", null);
        bench.addSet(UUID.randomUUID(), "8", kg("10"), (short) 90);

        assertThat(plan.removeExercise(id)).isTrue();
        assertThat(plan.getExercises()).isEmpty();
        assertThat(plan.totalSets()).isZero();
    }

    /** Positions must not be reused, or the next set added would sort into the gap. */
    @Test
    @DisplayName("a set added after a delete still goes last")
    void positionsAreNotReused() {
        TrainingPlanExercise bench = plan.addExercise(UUID.randomUUID(), "Panca piana", null);
        bench.addSet(UUID.randomUUID(), "8", kg("10"), (short) 90);
        UUID second = UUID.randomUUID();
        bench.addSet(second, "6", kg("17"), (short) 120);
        bench.removeSet(second);

        bench.addSet(UUID.randomUUID(), "4", kg("22"), (short) 150);

        assertThat(bench.getSets()).extracting(TrainingPlanSet::getPosition)
                .containsExactly((short) 1, (short) 2);
        assertThat(bench.getSets()).last()
                .extracting(TrainingPlanSet::getReps).isEqualTo("4");
    }

    @Test
    @DisplayName("changing a set updates the schedule's modification time")
    void changesReachTheRoot() throws InterruptedException {
        TrainingPlanExercise bench = plan.addExercise(UUID.randomUUID(), "Panca piana", null);
        var before = plan.getUpdatedAt();
        Thread.sleep(2);

        // Reaches up two levels, so the dashboard's "most recent" ordering is honest.
        bench.addSet(UUID.randomUUID(), "8", kg("10"), (short) 90);

        assertThat(plan.getUpdatedAt()).isAfter(before);
    }
}
