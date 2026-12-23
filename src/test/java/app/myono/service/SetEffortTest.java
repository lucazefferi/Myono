package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.ExerciseKey;
import app.myono.model.WorkoutExerciseLog;
import app.myono.model.WorkoutSession;
import app.myono.model.WorkoutSetLog;

/**
 * What a ticked set is worth (23/12, Luca: «mettere in correlazione ripetizioni, serie e carico»): from a half to one by how
 * close its kg and its reps came to the athlete's best in that exercise, done the same way.
 */
class SetEffortTest {

    private final WorkoutSession session = new WorkoutSession(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "Braccia");

    private WorkoutExerciseLog exercise(String name) {
        return session.addExercise(UUID.randomUUID(), UUID.randomUUID(), name);
    }

    private static void set(WorkoutExerciseLog exercise, String reps, String kg, boolean done) {
        WorkoutSetLog set = exercise.addSet(UUID.randomUUID(), reps, kg == null ? null : new BigDecimal(kg), (short) 60);
        if (done) {
            set.toggle();
        }
    }

    private static int reps(WorkoutSetLog set) {
        return set.getReps() == null || set.getReps().isBlank() ? 0 : Integer.parseInt(set.getReps());
    }

    @Test
    @DisplayName("la forza di una serie: i chili alzati dalle ripetizioni fino a 30, o le ripetizioni senza carico")
    void theStrengthOfASet() {
        assertThat(SetEffort.strength(new BigDecimal("60"), 10)).isCloseTo(80, within(.001));
        assertThat(SetEffort.strength(new BigDecimal("20"), 30)).isCloseTo(40, within(.001));
        assertThat(SetEffort.strength(new BigDecimal("20"), 80)).as("oltre 30 ripetizioni non cresce più").isCloseTo(40, within(.001));
        assertThat(SetEffort.strength(null, 12)).isEqualTo(12);
        assertThat(SetEffort.strength(BigDecimal.ZERO, 12)).as("zero chili è senza carico").isEqualTo(12);
        assertThat(SetEffort.strength(new BigDecimal("60"), 0)).isZero();
    }

    @Test
    @DisplayName("quanto vale: una intera al proprio meglio o sopra, mai meno di mezza, niente senza ripetizioni")
    void whatASetIsWorth() {
        assertThat(SetEffort.worth(80, 80)).isEqualTo(1);
        assertThat(SetEffort.worth(90, 80)).as("un meglio nuovo è una serie intera").isEqualTo(1);
        assertThat(SetEffort.worth(40, 80)).isCloseTo(.75, within(.001));
        assertThat(SetEffort.worth(1, 1000)).isCloseTo(.5, within(.001));
        assertThat(SetEffort.worth(0, 80)).isZero();
    }

    @Test
    @DisplayName("le serie di un esercizio: spuntate, misurate sul meglio dello storico e della seduta stessa")
    void theSetsOfAnExercise() {
        WorkoutExerciseLog curl = exercise("Curl");
        set(curl, "10", "7", true);
        set(curl, "10", "14", true);
        set(curl, "10", "14", true);
        set(curl, "10", "20", false);
        set(curl, "", "14", true);

        assertThat(SetEffort.sets(curl, Map.of(), SetEffortTest::reps)).as("riscaldamento a metà carico: tre quarti, poi due intere")
                .isCloseTo(2.75, within(.001));
        Map<String, Double> stronger = Map.of(ExerciseKey.slot(curl.key().value(), false, true), 14 * 4 / 3.0 * 2);
        assertThat(SetEffort.sets(curl, stronger, SetEffortTest::reps)).as("contro un meglio doppio: .625 + .75 + .75")
                .isCloseTo(2.125, within(.001));
    }

    @Test
    @DisplayName("un lato alla volta, e senza carico, hanno il loro meglio: non si misurano su quello a due braccia")
    void everyWayHasItsOwnBest() {
        WorkoutExerciseLog pushDown = exercise("Push down");
        pushDown.singleLimb(true);
        set(pushDown, "10", "12", true);
        set(pushDown, "12", null, true);
        String key = pushDown.key().value();

        assertThat(SetEffort.sets(pushDown, Map.of(ExerciseKey.slot(key, false, true), 64.0), SetEffortTest::reps))
                .as("il meglio a due braccia non conta per il braccio singolo").isCloseTo(2, within(.001));
        assertThat(SetEffort.sets(pushDown, Map.of(ExerciseKey.slot(key, true, true), 32.0, ExerciseKey.slot(key, true, false), 24.0),
                SetEffortTest::reps)).as("16 su 32 con il carico, 12 su 24 senza").isCloseTo(1.5, within(.001));
        assertThat(ExerciseKey.slot(key, true, true)).isNotEqualTo(ExerciseKey.slot(key, false, true))
                .isNotEqualTo(ExerciseKey.slot(key, true, false));
    }
}
