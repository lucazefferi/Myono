package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import app.myono.model.SportType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The one number in the application that nothing measured.
 *
 * <p>Every other calorie figure comes from a watch. This one is derived from a body mass and a
 * stopwatch, and the risk it carries is specific: it feeds the nutrition page, where an
 * over-estimate turns into permission to eat. So the tests below check the arithmetic against the
 * published MET equation, and then check the three refusals — no weight, no duration, and a session
 * so long that the elapsed time is measuring a forgotten phone rather than a workout.
 */
class WorkoutEnergyEstimateTest {

    private final WorkoutEnergyEstimate estimate = new WorkoutEnergyEstimate();

    /**
     * kcal/min = MET × 3.5 × kg / 200. At 3.5 MET and 80 kg that is 4.9 kcal a minute, so a
     * forty-five minute session is 220.5, which rounds to 221.
     */
    @Test
    @DisplayName("the MET equation, worked through by hand")
    void followsTheMetEquation() {
        assertThat(estimate.estimateKcal(SportType.STRENGTH, 45 * 60, new BigDecimal("80"))).isEqualTo(221);

        // Half the time is half the energy; the equation is linear in both inputs.
        assertThat(estimate.estimateKcal(SportType.STRENGTH, 45 * 60, new BigDecimal("40"))).isEqualTo(110);
        assertThat(estimate.estimateKcal(SportType.STRENGTH, 90 * 60, new BigDecimal("80"))).isEqualTo(441);
    }

    /**
     * Deliberately the Compendium's <em>moderate</em> figure, not its vigorous one. The duration
     * being multiplied is wall-clock time including every rest between sets, and treating that as
     * vigorous effort is how an hour of lifting becomes 800 calories on the nutrition page.
     */
    @Test
    @DisplayName("an hour of lifting is a couple of hundred calories, not several hundred")
    void doesNotOverstateAGymSession() {
        Integer hour = estimate.estimateKcal(SportType.STRENGTH, 60 * 60, new BigDecimal("80"));

        assertThat(hour).isBetween(250, 320);
    }

    @Test
    @DisplayName("no weight on the profile, no estimate")
    void refusesWithoutABodyMass() {
        assertThat(estimate.estimateKcal(SportType.STRENGTH, 45 * 60, null)).isNull();
        assertThat(estimate.estimateKcal(SportType.STRENGTH, 45 * 60, BigDecimal.ZERO)).isNull();
        assertThat(estimate.estimateKcal(SportType.STRENGTH, 45 * 60, new BigDecimal("-70"))).isNull();
    }

    @Test
    @DisplayName("no duration, no estimate")
    void refusesWithoutADuration() {
        assertThat(estimate.estimateKcal(SportType.STRENGTH, null, new BigDecimal("80"))).isNull();
        assertThat(estimate.estimateKcal(SportType.STRENGTH, 0, new BigDecimal("80"))).isNull();
        assertThat(estimate.estimateKcal(SportType.STRENGTH, -60, new BigDecimal("80"))).isNull();
    }

    /**
     * A session left open overnight is the case this cap exists for. Nine hours of "training" at
     * 4.9 kcal a minute would be 2600 calories, which on the nutrition page reads as a day's food
     * earned by forgetting to press a button.
     */
    @Test
    @DisplayName("an abandoned session stops earning calories after three hours")
    void stopsCreditingAfterThreeHours() {
        Integer threeHours = estimate.estimateKcal(SportType.STRENGTH, 3 * 3600, new BigDecimal("80"));
        Integer nineHours = estimate.estimateKcal(SportType.STRENGTH, 9 * 3600, new BigDecimal("80"));

        assertThat(threeHours).isEqualTo(882);
        assertThat(nineHours).isEqualTo(threeHours);
    }

    /** A workout that happened did not cost nothing, and a 0 in the history reads as a bug. */
    @Test
    @DisplayName("a very short workout still costs something")
    void neverRoundsDownToNothing() {
        assertThat(estimate.estimateKcal(SportType.STRENGTH, 5, new BigDecimal("40"))).isGreaterThanOrEqualTo(1);
    }
}
