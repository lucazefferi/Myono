package app.koraei.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The readiness scale.
 *
 * <p>Worth testing directly: it is the single number the whole dashboard is built around, it is
 * pure arithmetic with no dependencies, and it already shipped once with the curve pointing the
 * wrong way — an athlete who had rested all week was told "caution, 64/100".
 */
class DashboardSummaryTest {

    /** A summary with only the two figures readiness depends on. */
    private static DashboardSummary withLoad(double acute, double chronic) {
        Double ratio = chronic > 0 ? acute / chronic : null;
        return new DashboardSummary(acute, chronic, ratio, List.of(),
                new DashboardSummary.VolumeBasis(0, false), List.of());
    }

    @Test
    @DisplayName("a week with no training at all is full readiness, not a warning")
    void restedWeekIsReady() {
        DashboardSummary summary = withLoad(0, 25);

        assertThat(summary.readiness()).isEqualTo(100);
        assertThat(summary.readinessLabel()).isEqualTo("rested");
        assertThat(summary.isLoadSpiking()).isFalse();
    }

    @Test
    @DisplayName("a lighter-than-usual week is still full readiness")
    void taperIsReady() {
        assertThat(withLoad(12, 25).readiness()).isEqualTo(100);
        assertThat(withLoad(12, 25).readinessLabel()).isEqualTo("ready");
    }

    @Test
    @DisplayName("a week matching the usual load is full readiness")
    void matchedWeekIsReady() {
        assertThat(withLoad(25, 25).readiness()).isEqualTo(100);
        assertThat(withLoad(25, 25).readinessLabel()).isEqualTo("ready");
    }

    @Test
    @DisplayName("the score and the spike warning never contradict each other")
    void warningLineIsNotLabelledReady() {
        // 1.5 is where isLoadSpiking() starts warning. The ring must not still say "ready" there,
        // or the page tells the athlete two opposite things at once.
        DashboardSummary atTheLine = withLoad(37.5, 25);
        assertThat(atTheLine.acuteChronicRatio()).isEqualTo(1.5);
        assertThat(atTheLine.readinessLabel()).isNotEqualTo("ready");

        DashboardSummary spiking = withLoad(40, 25);
        assertThat(spiking.isLoadSpiking()).isTrue();
        assertThat(spiking.readinessLabel()).isNotEqualTo("ready");
    }

    @ParameterizedTest(name = "ratio {0} -> {1}")
    @DisplayName("the curve is flat up to 1.3 and falls only above it")
    @CsvSource({
        "0.0,  100",
        "0.4,  100",
        "0.8,  100",
        "1.0,  100",
        "1.3,  100",
        "1.5,   70",
        "1.7,   40",
        "2.0,   10",
        "5.0,   10",
    })
    void curveShape(double ratio, int expected) {
        assertThat(withLoad(ratio * 100, 100).readiness()).isEqualTo(expected);
    }

    @Test
    @DisplayName("the score never leaves 10-100, however extreme the ratio")
    void scoreStaysInRange() {
        assertThat(withLoad(10_000, 1).readiness()).isEqualTo(10);
        assertThat(withLoad(0, 1).readiness()).isEqualTo(100);
    }

    @Test
    @DisplayName("no baseline means no score, rather than a made-up one")
    void firstEverWeekHasNoScore() {
        DashboardSummary summary = withLoad(120, 0);

        assertThat(summary.acuteChronicRatio()).isNull();
        assertThat(summary.readiness()).isNull();
        assertThat(summary.readinessLabel()).isEqualTo("unknown");
    }

    @Test
    @DisplayName("the ring is empty when there is no score, and full at 100")
    void dashOffsetMatchesTheScore() {
        double circumference = 400;

        assertThat(withLoad(120, 0).readinessDashOffset(circumference)).isEqualTo(400);
        assertThat(withLoad(0, 25).readinessDashOffset(circumference)).isEqualTo(0);
        // 1.7 scores 40, so 60% of the ring is left unfilled.
        assertThat(withLoad(170, 100).readinessDashOffset(circumference)).isEqualTo(240);
    }

    @Test
    @DisplayName("bar heights round to the 5% steps the stylesheet declares")
    void barHeightsSnapToDeclaredClasses() {
        assertThat(point(0).heightClass()).isEqualTo("bar-0");
        assertThat(point(42).heightClass()).isEqualTo("bar-40");
        assertThat(point(43).heightClass()).isEqualTo("bar-45");
        assertThat(point(100).heightClass()).isEqualTo("bar-100");
        // Out-of-range input is clamped rather than producing a class that does not exist.
        assertThat(point(140).heightClass()).isEqualTo("bar-100");
        assertThat(point(-20).heightClass()).isEqualTo("bar-0");
    }

    private static DashboardSummary.WeeklyVolumePoint point(double percentOfMax) {
        return new DashboardSummary.WeeklyVolumePoint("01/01", 10, 3600, 1, percentOfMax, null);
    }
}
