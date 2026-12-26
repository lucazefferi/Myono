package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.WorkoutCost;
import app.myono.repository.EffortRepository.DoneSet;
import app.myono.repository.EffortRepository.Recent;

/**
 * Quanto costa un allenamento alla condizione (07/11), dal dato più fidato: lo sforzo detto, il cardiofrequenzimetro, il
 * contenuto contro i test dell'atleta (Luca: «I coefficienti si basano sui risultati dei test a inizio piano e periodici,
 * sono lì apposta»), la durata per sport.
 */
class WhatAWorkoutCostsTest {

    private static final Instant START = Instant.parse("2026-11-06T17:00:00Z");
    private static final UUID SESSION = UUID.randomUUID();
    private static final Map<StrengthTestLoads.Lift, BigDecimal> SQUAT_100 = Map.of(StrengthTestLoads.Lift.SQUAT,
            new BigDecimal("100"));

    private static Recent gym(Integer effort, Double trimp) {
        return new Recent(UUID.randomUUID(), START, 3600, "STRENGTH", trimp, effort, null, SESSION);
    }

    private static Recent run(int seconds, double metres) {
        return new Recent(UUID.randomUUID(), START, seconds, "RUNNING", null, null, metres, null);
    }

    private static List<DoneSet> squats(String kg, int sets, int rest) {
        return java.util.stream.IntStream.range(0, sets)
                .mapToObj(i -> new DoneSet(SESSION, "Back squat", new BigDecimal(kg), "5", rest)).toList();
    }

    @Test
    @DisplayName("lo sforzo detto vince sul cardiofrequenzimetro, che vince sul contenuto")
    void theMostTrustedFirst() {
        assertThat(WorkoutCosts.costOf(gym(9, 120.0), squats("85", 5, 120), SQUAT_100, null).basis())
                .isEqualTo(WorkoutCost.Basis.EFFORT);
        assertThat(WorkoutCosts.costOf(gym(null, 120.0), squats("85", 5, 120), SQUAT_100, null).basis())
                .isEqualTo(WorkoutCost.Basis.HEART_RATE);
        assertThat(WorkoutCosts.costOf(gym(null, null), squats("85", 5, 120), SQUAT_100, null).basis())
                .isEqualTo(WorkoutCost.Basis.CONTENT);
        assertThat(WorkoutCosts.costOf(gym(null, null), List.of(), Map.of(), null).basis())
                .isEqualTo(WorkoutCost.Basis.DURATION);
    }

    @Test
    @DisplayName("in palestra il carico contro il massimale del test: vicino al massimale pesa di più")
    void theLoadAgainstTheTest() {
        // 80×5 con Brzycki è un massimale di 90: il 90% di quello del test.
        double heavy = WorkoutCosts.gymIntensity(squats("80", 5, 120), SQUAT_100, 3600).orElseThrow();
        double light = WorkoutCosts.gymIntensity(squats("55", 5, 120), SQUAT_100, 3600).orElseThrow();

        assertThat(heavy).isCloseTo(1.1, within(0.05));
        assertThat(light).isLessThan(0.6);
        assertThat(WorkoutCosts.gymIntensity(squats("80", 5, 45), SQUAT_100, 3600).orElseThrow())
                .as("con meno di un minuto di riposo pesa di più").isGreaterThan(heavy);
    }

    @Test
    @DisplayName("senza un test di forza conta il ritmo delle serie")
    void withoutATestTheRhythm() {
        double dense = WorkoutCosts.gymIntensity(squats("60", 30, 90), Map.of(), 3600).orElseThrow();
        double sparse = WorkoutCosts.gymIntensity(squats("60", 8, 90), Map.of(), 3600).orElseThrow();

        assertThat(dense).isCloseTo(1.0, within(0.01));
        assertThat(sparse).isLessThan(dense);
    }

    @Test
    @DisplayName("il ritmo delle serie da solo non legge mai una seduta più dura di un'ora dura (21/12)")
    void theRhythmHasACeiling() {
        assertThat(WorkoutCosts.gymIntensity(squats("60", 36, 90), Map.of(), 3000).orElseThrow())
                .as("36 serie in 50 minuti").isCloseTo(1.0, within(0.01));
    }

    @Test
    @DisplayName("le ripetute si leggono al passo dei giri veloci, non alla media con i recuperi (21/12)")
    void intervalsAtTheirWorkPace() {
        Recent intervals = new Recent(UUID.randomUUID(), START, 3000, "RUNNING", null, null, 8000.0, null, "4x800",
                "HEALTHKIT", 800.0, 3200.0);
        Recent sameWithoutLaps = new Recent(UUID.randomUUID(), START, 3000, "RUNNING", null, null, 8000.0, null);

        assertThat(WorkoutCosts.runIntensity(intervals, 270.0).orElseThrow()).as("3:20 al km sui giri veloci")
                .isGreaterThan(1.2);
        assertThat(WorkoutCosts.runIntensity(sameWithoutLaps, 270.0).orElseThrow()).as("la media, 6:15 al km")
                .isCloseTo(WorkoutCosts.LEAST_RUN_INTENSITY, within(0.01));
    }

    @Test
    @DisplayName("una corsa letta dal passo non pesa mai meno di metà di un'ora dura (21/12)")
    void aRunIsMoreThanAWalk() {
        assertThat(WorkoutCosts.runIntensity(run(4200, 8000), 270.0).orElseThrow())
                .isEqualTo(WorkoutCosts.LEAST_RUN_INTENSITY);
    }

    @Test
    @DisplayName("nella corsa il passo contro il migliore dei test e delle gare: al passo di gara un'ora è dura")
    void thePaceAgainstTheReference() {
        double atRace = WorkoutCosts.runIntensity(run(3000, 10_000), 300.0).orElseThrow();
        double easy = WorkoutCosts.runIntensity(run(3600, 10_000), 300.0).orElseThrow();

        assertThat(atRace).isCloseTo(1.0, within(0.01));
        assertThat(easy).isLessThan(0.6);
        assertThat(WorkoutCosts.runIntensity(run(3600, 10_000), null)).as("senza riferimento, la durata").isEmpty();
    }

    @Test
    @DisplayName("il passo di riferimento è il migliore da almeno tre chilometri")
    void theReferencePace() {
        var fiveK = org.mockito.Mockito.mock(app.myono.model.AthleteResult.class);
        org.mockito.Mockito.when(fiveK.getDurationSeconds()).thenReturn(1350);
        org.mockito.Mockito.when(fiveK.getDistanceMetres()).thenReturn(new BigDecimal("5000"));
        var oneK = org.mockito.Mockito.mock(app.myono.model.AthleteResult.class);
        org.mockito.Mockito.when(oneK.getDurationSeconds()).thenReturn(200);
        org.mockito.Mockito.when(oneK.getDistanceMetres()).thenReturn(new BigDecimal("1000"));

        assertThat(WorkoutCosts.referencePace(List.of(fiveK, oneK))).as("4:30 al km, il chilometro no").isEqualTo(270.0);
    }

    @Test
    @DisplayName("un test si fa al massimo: pesa almeno un'ora dura, e il riscaldamento registrato a parte resta com'era")
    void aTestWeighsAtLeastAHardHour() {
        java.time.ZoneId rome = java.time.ZoneId.of("Europe/Rome");
        Recent test = new Recent(UUID.randomUUID(), Instant.parse("2026-12-26T15:53:00Z"), 1512, "RUNNING", 30.0, null,
                5000.0, null);
        Recent warmUp = new Recent(UUID.randomUUID(), Instant.parse("2026-12-26T15:30:00Z"), 600, "RUNNING", 8.0, null,
                1500.0, null);
        Recent gymTheDayBefore = new Recent(UUID.randomUUID(), Instant.parse("2026-12-25T10:00:00Z"), 3600, "STRENGTH",
                40.0, null, null, null);
        List<Recent> workouts = List.of(test, warmUp, gymTheDayBefore);
        List<WorkoutCost> costs = workouts.stream().map(one -> WorkoutCosts.costOf(one, List.of(), Map.of(), null)).toList();
        app.myono.model.AthleteEvent fiveK = new app.myono.model.AthleteEvent(UUID.randomUUID(),
                java.time.LocalDate.of(2026, 12, 26), app.myono.model.EventKind.TEST, "Test 5 km", null,
                app.myono.model.SportType.RUNNING);

        List<WorkoutCost> weighed = WorkoutCosts.withTheTests(costs, workouts, List.of(fiveK), rome);

        assertThat(costs.get(0).points()).as("al battito era un allenamento qualunque").isLessThan(WorkoutCost.HARD_HOUR);
        assertThat(weighed.get(0).points()).as("26/12: «deve pesare molto»").isEqualTo(WorkoutCost.HARD_HOUR);
        assertThat(weighed.get(1)).as("il riscaldamento").isEqualTo(costs.get(1));
        assertThat(weighed.get(2)).as("la palestra del giorno prima").isEqualTo(costs.get(2));
        assertThat(WorkoutCosts.withTheTests(costs, workouts, List.of(), rome)).isEqualTo(costs);
    }
}
