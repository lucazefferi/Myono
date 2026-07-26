package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.koraei.dto.HeartRateZone;

/** Tests for heart-rate zone calculation (RF-08). */
class HeartRateZoneCalculatorTest {

    private final HeartRateZoneCalculator calculator = new HeartRateZoneCalculator();

    @Test
    @DisplayName("zone bounds follow the conventional percentages of maximum")
    void computesBounds() {
        int[] bounds = calculator.zoneBounds(190);

        // 50/60/70/80/90% of 190.
        assertThat(bounds).containsExactly(95, 114, 133, 152, 171);
    }

    @Test
    @DisplayName("maximum heart rate is estimated as 220 minus age")
    void estimatesMaxHeartRate() {
        LocalDate fortyYearsAgo = LocalDate.now().minusYears(40);

        assertThat(calculator.estimateMaxHeartRate(fortyYearsAgo)).isEqualTo(180);
    }

    @Test
    @DisplayName("an unknown or implausible birth date falls back to a neutral default")
    void handlesMissingBirthDate() {
        assertThat(calculator.estimateMaxHeartRate(null)).isEqualTo(190);
        assertThat(calculator.estimateMaxHeartRate(LocalDate.now().plusYears(1))).isEqualTo(190);
        assertThat(calculator.estimateMaxHeartRate(LocalDate.now().minusYears(200))).isEqualTo(190);
    }

    @Test
    @DisplayName("percentages describe how the session was actually run")
    void computesPercentages() {
        // 600 s easy, 1,200 s steady, 200 s hard.
        int[] seconds = {600, 1_200, 200, 0, 0};

        List<HeartRateZone> zones = calculator.toZones(seconds, 190);

        assertThat(zones).hasSize(5);
        assertThat(zones.get(0).percentage()).isCloseTo(30.0, org.assertj.core.data.Offset.offset(0.1));
        assertThat(zones.get(1).percentage()).isCloseTo(60.0, org.assertj.core.data.Offset.offset(0.1));
        assertThat(zones.get(2).percentage()).isCloseTo(10.0, org.assertj.core.data.Offset.offset(0.1));
        assertThat(zones.stream().mapToDouble(HeartRateZone::percentage).sum())
                .isCloseTo(100.0, org.assertj.core.data.Offset.offset(0.01));
    }

    @Test
    @DisplayName("a session without heart-rate data yields no zones at all")
    void returnsEmptyWithoutData() {
        // Showing five zones at 0% would imply the athlete trained without effort; showing nothing
        // lets the page say honestly that there is no heart-rate data.
        assertThat(calculator.toZones(new int[] {0, 0, 0, 0, 0}, 190)).isEmpty();
    }

    @Test
    @DisplayName("the top zone has no ceiling")
    void topZoneIsOpenEnded() {
        List<HeartRateZone> zones = calculator.toZones(new int[] {0, 0, 0, 0, 60}, 190);

        // An athlete can beat the maximum their profile assumes; the chart must not drop those
        // seconds on the floor.
        assertThat(zones.get(4).upperBpm()).isEqualTo(Integer.MAX_VALUE);
    }
}
