package app.koraei.analytics.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Tests for TRIMP (spec §9.4).
 *
 * <p>These matter more than they look: the number produced here feeds the dashboard, the
 * acute:chronic ratio and eventually the coach's advice about overtraining. A silent error would
 * not crash anything — it would just give an athlete confidently wrong guidance.
 */
class TrainingLoadCalculatorTest {

    private final TrainingLoadCalculator calculator = new TrainingLoadCalculator();

    @Test
    @DisplayName("a harder session scores higher than an easy one of the same length")
    void intensityDominatesEqualDurations() {
        Double easy = calculator.calculate(3600, 120, 190, 60);
        Double hard = calculator.calculate(3600, 170, 190, 60);

        assertThat(easy).isNotNull();
        assertThat(hard).isNotNull();
        assertThat(hard).isGreaterThan(easy);
    }

    @Test
    @DisplayName("the intensity weighting is exponential, not linear")
    void weightingIsExponential() {
        // This is the property that makes an interval session and a long easy run comparable:
        // doubling how hard you go counts for far more than doubling how long you go.
        double moderate = calculator.calculate(3600, 130, 190, 60);
        double intense = calculator.calculate(3600, 180, 190, 60);

        double ratioOfEffort = (180.0 - 60) / (130 - 60); // ~1.7x the heart-rate reserve
        double ratioOfScore = intense / moderate;

        assertThat(ratioOfScore).isGreaterThan(ratioOfEffort);
    }

    @Test
    @DisplayName("twice the time at the same intensity is twice the load")
    void scalesLinearlyWithDuration() {
        double oneHour = calculator.calculate(3600, 150, 190, 60);
        double twoHours = calculator.calculate(7200, 150, 190, 60);

        assertThat(twoHours).isCloseTo(oneHour * 2, org.assertj.core.data.Offset.offset(0.001));
    }

    @Test
    @DisplayName("without heart-rate data there is no load, rather than a made-up one")
    void returnsNullWhenHeartRateIsMissing() {
        // A treadmill session recorded without a strap has no measurable intensity. Reporting zero
        // would quietly deflate the athlete's weekly totals; reporting nothing is honest.
        assertThat(calculator.calculate(3600, null, 190, 60)).isNull();
        assertThat(calculator.calculate(3600, 150, null, 60)).isNull();
    }

    @Test
    @DisplayName("a zero-length session has no load")
    void returnsNullForEmptySession() {
        assertThat(calculator.calculate(0, 150, 190, 60)).isNull();
        assertThat(calculator.calculate(null, 150, 190, 60)).isNull();
    }

    @Test
    @DisplayName("nonsensical profile data yields no score instead of a negative one")
    void guardsAgainstImpossibleHeartRates() {
        // Max at or below resting cannot happen in a real athlete, but a typo in the profile can
        // produce it — and a negative training load would corrupt every total built on it.
        assertThat(calculator.calculate(3600, 150, 50, 60)).isNull();
    }

    @Test
    @DisplayName("an average at resting scores zero, which is a real answer")
    void returnsZeroForNoStimulus() {
        assertThat(calculator.calculate(3600, 60, 190, 60)).isEqualTo(0.0);
    }

    @Test
    @DisplayName("the default resting rate is used when the athlete has not measured one")
    void appliesDefaultRestingHeartRate() {
        Double withExplicitDefault = calculator.calculate(3600, 150, 190, TrainingLoadCalculator.DEFAULT_RESTING_HR);
        Double withNull = calculator.calculate(3600, 150, 190, null);

        assertThat(withNull).isEqualTo(withExplicitDefault);
    }
}
