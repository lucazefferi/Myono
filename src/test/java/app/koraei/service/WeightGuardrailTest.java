package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The one place the application refuses something an athlete typed about their own body.
 *
 * <p>Which makes both directions worth pinning. A floor that fails to refuse is a floor that does
 * nothing; a floor that refuses too much makes the app unusable for people it was not aimed at, and
 * they have no way to satisfy it. The tests below therefore assert what is accepted at least as
 * carefully as what is not.
 */
class WeightGuardrailTest {

    private final WeightGuardrail guardrail = new WeightGuardrail();

    private static BigDecimal kg(String value) {
        return new BigDecimal(value);
    }

    /**
     * BMI 18.5 at 1.78 m is 58.6154 kg, published as 58.7.
     *
     * <p>Rounded up, and the tenth of a kilogram matters: 58.6 would be a published floor that is
     * itself below the line, so an athlete who obeyed the number to the letter would still land at
     * BMI 18.498. A floor rounds away from the thing it is protecting against.
     */
    @ParameterizedTest
    @DisplayName("the floor is BMI 18.5 for the athlete's own height, rounded up")
    @CsvSource({"178,58.7", "160,47.4", "190,66.8", "150,41.7"})
    void computesTheFloorFromHeight(String heightCm, String expectedKg) {
        assertThat(guardrail.minimumSafeWeightKg(kg(heightCm))).isEqualByComparingTo(kg(expectedKg));
    }

    @Test
    @DisplayName("a target below the floor is refused, and a target on it is not")
    void refusesBelowTheFloor() {
        BigDecimal height = kg("178");

        // The floor for 1.78 m is 58.6154 kg, published as 58.7.
        assertThat(guardrail.reject(kg("55"), height, kg("80")))
                .isEqualTo("goals.error.targetWeightUnsafe");
        assertThat(guardrail.reject(kg("58.5"), height, kg("80")))
                .isEqualTo("goals.error.targetWeightUnsafe");
        assertThat(guardrail.reject(kg("58.7"), height, kg("80"))).isNull();
        assertThat(guardrail.reject(kg("72"), height, kg("80"))).isNull();
    }

    /**
     * No ceiling, on purpose. BMI is a population statistic and a poor description of one person: a
     * lean, heavily muscled athlete sits above 25 with no fat to lose, and refusing their target
     * would be this class pretending to know something it does not.
     */
    @Test
    @DisplayName("a high target is not refused, because BMI cannot tell muscle from fat")
    void doesNotRefuseHighTargets() {
        assertThat(guardrail.reject(kg("110"), kg("178"), kg("105"))).isNull();
    }

    /**
     * Guessing a height in order to refuse somebody would be arbitrary, and they would have no way
     * to satisfy the refusal. Without one, the target is accepted.
     */
    @Test
    @DisplayName("with no height there is no floor, and nothing is refused for being low")
    void acceptsWhenHeightIsUnknown() {
        assertThat(guardrail.minimumSafeWeightKg(null)).isNull();
        assertThat(guardrail.reject(kg("40"), null, kg("80"))).isNull();
        assertThat(guardrail.reject(kg("40"), kg("0"), kg("80"))).isNull();
    }

    @Test
    @DisplayName("a change of more than 60 kg reads as a typo, in either direction")
    void catchesAMisplacedDecimalPoint() {
        assertThat(guardrail.reject(kg("300"), kg("178"), kg("80")))
                .isEqualTo("goals.error.targetWeightFarFetched");
        // 40 kg down from 130 is a real plan, and is accepted.
        assertThat(guardrail.reject(kg("90"), kg("178"), kg("130"))).isNull();
    }

    /**
     * The safety refusal wins over the typo refusal: told only "check the number", an athlete would
     * correct the number and be refused again, without ever learning why.
     */
    @Test
    @DisplayName("an unsafe target is reported as unsafe even when it is also far-fetched")
    void safetyIsReportedFirst() {
        assertThat(guardrail.reject(kg("10"), kg("178"), kg("120")))
                .isEqualTo("goals.error.targetWeightUnsafe");
    }

    @Test
    @DisplayName("no target at all is not a refusal")
    void noTargetIsFine() {
        assertThat(guardrail.reject(null, kg("178"), kg("80"))).isNull();
    }

    @Test
    @DisplayName("zero and negative are refused as nonsense, not as unsafe")
    void refusesNonsense() {
        assertThat(guardrail.reject(kg("0"), kg("178"), kg("80")))
                .isEqualTo("goals.error.targetWeightInvalid");
        assertThat(guardrail.reject(kg("-5"), kg("178"), kg("80")))
                .isEqualTo("goals.error.targetWeightInvalid");
    }
}
