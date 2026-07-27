package app.koraei.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The routine aggregate, and the isolation that comes from it being one.
 *
 * <p>Days and exercises have no repository: they are only ever reached through the plan, which is
 * loaded by {@code (id, userId)}. That is the whole tenant check, so the tests that matter most
 * here are the ones proving an id from somebody else's routine finds nothing.
 */
class TrainingPlanTest {

    private static final UUID OWNER = UUID.randomUUID();

    private TrainingPlan plan;

    @BeforeEach
    void setUp() {
        plan = new TrainingPlan(UUID.randomUUID(), OWNER, "Routine");
    }

    @Test
    @DisplayName("days are numbered in the order they are added")
    void daysAreOrdered() {
        plan.addDay(UUID.randomUUID(), "Push");
        plan.addDay(UUID.randomUUID(), "Pull");
        plan.addDay(UUID.randomUUID(), "Legs");

        assertThat(plan.getDays()).extracting(TrainingPlanDay::getName)
                .containsExactly("Push", "Pull", "Legs");
        assertThat(plan.getDays()).extracting(TrainingPlanDay::getPosition)
                .containsExactly((short) 1, (short) 2, (short) 3);
    }

    /**
     * Positions must not be reused after a delete, or the next day added would sort into the gap
     * and land in the middle of the routine instead of at the end.
     */
    @Test
    @DisplayName("a day added after a delete still goes last")
    void positionsAreNotReused() {
        plan.addDay(UUID.randomUUID(), "Push");
        UUID second = UUID.randomUUID();
        plan.addDay(second, "Pull");
        plan.removeDay(second);

        plan.addDay(UUID.randomUUID(), "Legs");

        assertThat(plan.getDays()).extracting(TrainingPlanDay::getPosition)
                .containsExactly((short) 1, (short) 2);
        assertThat(plan.getDays()).last()
                .extracting(TrainingPlanDay::getName).isEqualTo("Legs");
    }

    /**
     * The isolation test. A day id from another athlete's routine is not in this plan's list, so
     * every operation that takes one simply finds nothing — no separate ownership check to write,
     * and none to forget.
     */
    @Test
    @DisplayName("a day from another routine cannot be found or removed")
    void foreignDayIsInvisible() {
        plan.addDay(UUID.randomUUID(), "Push");
        TrainingPlan other = new TrainingPlan(UUID.randomUUID(), UUID.randomUUID(), "Theirs");
        UUID theirDay = UUID.randomUUID();
        other.addDay(theirDay, "Their day");

        assertThat(plan.day(theirDay)).isEmpty();
        assertThat(plan.removeDay(theirDay)).isFalse();
        assertThat(plan.getDays()).hasSize(1);
        assertThat(other.getDays()).hasSize(1);
    }

    @Test
    @DisplayName("deleting a day takes its exercises with it")
    void deletingADayRemovesItsExercises() {
        UUID dayId = UUID.randomUUID();
        TrainingPlanDay day = plan.addDay(dayId, "Push");
        day.addExercise(UUID.randomUUID(), "Bench", (short) 4, "8", (short) 90, null);

        assertThat(plan.removeDay(dayId)).isTrue();
        assertThat(plan.getDays()).isEmpty();
    }

    @Test
    @DisplayName("an exercise from another day cannot be removed")
    void foreignExerciseIsInvisible() {
        TrainingPlanDay push = plan.addDay(UUID.randomUUID(), "Push");
        TrainingPlanDay pull = plan.addDay(UUID.randomUUID(), "Pull");
        UUID rowId = UUID.randomUUID();
        pull.addExercise(rowId, "Row", (short) 4, "10", (short) 90, null);

        assertThat(push.removeExercise(rowId)).isFalse();
        assertThat(pull.getExercises()).hasSize(1);
    }

    @Test
    @DisplayName("changing anything updates the plan's modification time")
    void everyChangeTouchesThePlan() throws InterruptedException {
        var before = plan.getUpdatedAt();
        Thread.sleep(2);

        TrainingPlanDay day = plan.addDay(UUID.randomUUID(), "Push");
        assertThat(plan.getUpdatedAt()).isAfter(before);

        var afterDay = plan.getUpdatedAt();
        Thread.sleep(2);
        // Reaches up from the day, so a change two levels down is not silently invisible.
        day.addExercise(UUID.randomUUID(), "Bench", (short) 4, "8", (short) 90, null);
        assertThat(plan.getUpdatedAt()).isAfter(afterDay);
    }
}
