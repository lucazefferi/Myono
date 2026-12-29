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

        assertThat(SetEffort.done(curl, SetBests.Measure.NONE, SetEffortTest::reps).sets()).as("riscaldamento a metà carico: tre quarti, poi due intere")
                .isCloseTo(2.75, within(.001));
        Map<String, Double> stronger = Map.of(ExerciseKey.slot(curl.key().value(), false, true), 14 * 4 / 3.0 * 2);
        assertThat(SetEffort.done(curl, best(stronger), SetEffortTest::reps).sets()).as("contro un meglio doppio: .625 + .75 + .75")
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

        assertThat(SetEffort.done(pushDown, best(Map.of(ExerciseKey.slot(key, false, true), 64.0)), SetEffortTest::reps).sets())
                .as("il meglio a due braccia non conta per il braccio singolo").isCloseTo(2, within(.001));
        assertThat(SetEffort.done(pushDown, best(Map.of(ExerciseKey.slot(key, true, true), 32.0, ExerciseKey.slot(key, true, false), 24.0)),
                SetEffortTest::reps).sets()).as("16 su 32 con il carico, 12 su 24 senza").isCloseTo(1.5, within(.001));
        assertThat(SetEffort.done(pushDown, SetBests.Measure.NONE, SetEffortTest::reps).loadedKg())
                .as("10 × 12 per braccio, e i due bracci").isCloseTo(240, within(.001));
        assertThat(ExerciseKey.slot(key, true, true)).isNotEqualTo(ExerciseKey.slot(key, false, true))
                .isNotEqualTo(ExerciseKey.slot(key, true, false));
    }

    private static SetBests.Measure best(Map<String, Double> best) {
        return new SetBests.Measure(best, Map.of());
    }

    /** What a push down of three sets of ten counts for against this record: 1 without a bonus. */
    private double raisedBy(String kg, double record) {
        WorkoutExerciseLog pushDown = exercise("Push down");
        for (int i = 0; i < 3; i++) {
            set(pushDown, "10", kg, true);
        }
        SetEffort.Done done = SetEffort.done(pushDown,
                new SetBests.Measure(Map.of(), Map.of(ExerciseKey.slot(pushDown.key().value(), false, kg != null), record)),
                SetEffortTest::reps);
        double raise = done.sets() / 3;
        assertThat(done.loadedSets()).isCloseTo(kg == null ? 0 : 3 * raise, within(.001));
        assertThat(done.loadedKg()).isCloseTo(kg == null ? 0 : 30 * Double.parseDouble(kg) * raise, within(.001));
        return raise;
    }

    /**
     * 29/12, Davide: «assegna un bonus di % su un gruppo muscolare quando si supera il massimo a storico di almeno il 10%, sotto
     * il 10% niente bonus».
     */
    @Test
    @DisplayName("battere il record del 10% o più alza l'esercizio di altrettanto, fino al 30%; sotto il 10% niente")
    void aBeatenRecordIsWorthABonus() {
        assertThat(raisedBy("30", 30)).as("pari").isCloseTo(1, within(.001));
        assertThat(raisedBy("32.5", 30)).as("+8%").isCloseTo(1, within(.001));
        assertThat(raisedBy("33", 30)).as("+10% giusto").isCloseTo(1.10, within(.001));
        assertThat(raisedBy("36", 30)).as("+20%").isCloseTo(1.20, within(.001));
        assertThat(raisedBy("60", 30)).as("il doppio: il tetto").isCloseTo(1.30, within(.001));
        assertThat(raisedBy(null, 8)).as("a corpo libero contano le ripetizioni: 10 su 8").isCloseTo(1.25, within(.001));
    }

    @Test
    @DisplayName("un esercizio nuovo non ha un record da battere, e una serie non fatta non lo batte")
    void nothingToBeat() {
        WorkoutExerciseLog curl = exercise("Curl");
        set(curl, "10", "20", true);
        assertThat(SetEffort.done(curl, SetBests.Measure.NONE, SetEffortTest::reps).sets()).isCloseTo(1, within(.001));
        set(curl, "10", "40", false);
        String key = curl.key().value();
        assertThat(SetEffort.done(curl, new SetBests.Measure(Map.of(), Map.of(ExerciseKey.slot(key, false, true), 20.0)),
                SetEffortTest::reps).sets()).isCloseTo(1, within(.001));
        assertThat(SetEffort.done(curl, new SetBests.Measure(Map.of(), Map.of(ExerciseKey.slot(key, true, true), 10.0)),
                SetEffortTest::reps).sets()).as("il record a un braccio non è di quello a due").isCloseTo(1, within(.001));
    }
}
