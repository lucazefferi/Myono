package app.myono.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.WorkoutExerciseLogView;
import app.myono.dto.WorkoutSetLogView;

/**
 * «Braccio singolo» / «Gamba singola» (10/12, Davide: «le due spunte devono uscire solo se uno spunta braccio/gamba
 * singola»): a set of a single-limb exercise is done when both sides are, and switching the box never changes which sets
 * are done.
 */
class OneArmOrOneLegTest {

    private static WorkoutExerciseLog lunges() {
        WorkoutSession session = new WorkoutSession(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "Gambe");
        WorkoutExerciseLog lunges = session.addExercise(UUID.randomUUID(), UUID.randomUUID(), "Affondi bulgari");
        lunges.addSet(UUID.randomUUID(), "10", new BigDecimal("16"), (short) 90);
        lunges.addSet(UUID.randomUUID(), "10", new BigDecimal("16"), (short) 90);
        return lunges;
    }

    @Test
    @DisplayName("una serie a un lato è fatta solo con tutte e due le spunte, e togliere un lato la riapre")
    void aSetIsDoneWithBothSides() {
        WorkoutSetLog set = lunges().getSets().get(0);

        set.toggle(WorkoutSetLog.Side.LEFT);
        assertThat(set.isLeftDone()).isTrue();
        assertThat(set.isCompleted()).isFalse();

        set.toggle(WorkoutSetLog.Side.RIGHT);
        assertThat(set.isCompleted()).isTrue();
        assertThat(set.getCompletedAt()).isNotNull();

        set.toggle(WorkoutSetLog.Side.LEFT);
        assertThat(set.isCompleted()).isFalse();
        assertThat(set.getCompletedAt()).isNull();
        assertThat(set.isRightDone()).isTrue();
    }

    @Test
    @DisplayName("accendere e spegnere la casella lascia fatte le serie fatte, e da fare le altre")
    void theBoxKeepsWhatIsDone() {
        WorkoutExerciseLog lunges = lunges();
        WorkoutSetLog done = lunges.getSets().get(0);
        WorkoutSetLog left = lunges.getSets().get(1);
        done.toggle();

        lunges.singleLimb(true);
        assertThat(done.isLeftDone()).isTrue();
        assertThat(done.isRightDone()).isTrue();
        assertThat(left.isLeftDone()).isFalse();

        left.toggle(WorkoutSetLog.Side.LEFT);
        lunges.singleLimb(false);
        assertThat(done.isCompleted()).isTrue();
        assertThat(left.isCompleted()).isFalse();
        assertThat(left.isLeftDone()).isFalse();
    }

    @Test
    @DisplayName("il totale dei kg conta tutti e due i lati")
    void theTotalCountsBothSides() {
        List<WorkoutSetLogView> sets = List.of(new WorkoutSetLogView(UUID.randomUUID(), "10", new BigDecimal("16"),
                (short) 90, "10", new BigDecimal("16"), (short) 90, true));
        WorkoutExerciseLogView both = new WorkoutExerciseLogView(UUID.randomUUID(), "Affondi", null, false, null, false,
                sets, false, null, false, false, null, null, null, false, false, false);
        WorkoutExerciseLogView one = new WorkoutExerciseLogView(UUID.randomUUID(), "Affondi", null, false, null, false,
                sets, false, null, false, false, null, null, null, false, true, false);

        assertThat(both.liftedLabel(Locale.ITALIAN)).isEqualTo("160");
        assertThat(one.liftedLabel(Locale.ITALIAN)).isEqualTo("320");
    }
}
