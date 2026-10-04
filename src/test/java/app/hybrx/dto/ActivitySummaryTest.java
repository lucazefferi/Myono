package app.hybrx.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The two figures the last-session card derives rather than stores.
 *
 * <p>The zone was off by one when first written: the bounds array holds the floor of zone 1 in its
 * first slot, and counting up from 1 reported 158 bpm on a 190 maximum as zone 5 instead of 4.
 * Worth a test of its own precisely because the wrong answer looked like a right one — a plausible
 * zone number is not something anybody catches by reading the page.
 */
class ActivitySummaryTest {

    /** A 190 bpm maximum: floors at 50/60/70/80/90% are 95, 114, 133, 152, 171. */
    private static final int[] BOUNDS_190 = {95, 114, 133, 152, 171};

    private static ActivitySummary withHeartRate(Integer avgHr) {
        return new ActivitySummary(UUID.randomUUID(), Instant.now(), "RUNNING", null,
                3150, 10200.0, 309.0, avgHr, 176, 82.0, null, null, 720, "STRAVA", null, null, null, null);
    }

    @ParameterizedTest
    @DisplayName("the average heart rate lands in the zone whose floor it last cleared")
    @CsvSource({
        "94,1",   // below the floor of zone 1 is still recovery
        "95,1",   // exactly on the floor of zone 1
        "113,1",
        "114,2",
        "133,3",
        "158,4",  // 83% of 190 - the case that was reported as zone 5
        "152,4",
        "171,5",
        "190,5"
    })
    void mapsAverageHeartRateToItsZone(int avgHr, int expectedZone) {
        assertThat(withHeartRate(avgHr).zoneOf(BOUNDS_190)).isEqualTo(expectedZone);
    }

    @Test
    @DisplayName("no heart rate and no bounds both mean no zone, not a guessed one")
    void refusesToGuessAZone() {
        assertThat(withHeartRate(null).zoneOf(BOUNDS_190)).isNull();
        assertThat(withHeartRate(158).zoneOf(null)).isNull();
        assertThat(withHeartRate(158).zoneOf(new int[0])).isNull();
    }

    @Test
    @DisplayName("pace is shown as minutes and seconds, with the seconds always two digits")
    void formatsPace() {
        assertThat(paceOf(309.0)).isEqualTo("5:09");
        assertThat(paceOf(300.0)).isEqualTo("5:00");
        assertThat(paceOf(245.4)).isEqualTo("4:05");
        assertThat(paceOf(59.6)).isEqualTo("1:00");
    }

    /** A sport with no pace shows none, rather than "0:00". */
    @Test
    @DisplayName("a missing or zero pace produces nothing to render")
    void hasNoPaceWhenThereIsNone() {
        assertThat(paceOf(null)).isNull();
        assertThat(paceOf(0.0)).isNull();
    }

    private static String paceOf(Double paceSecondsPerKm) {
        return new ActivitySummary(UUID.randomUUID(), Instant.now(), "RUNNING", null,
                3150, 10200.0, paceSecondsPerKm, 158, 176, 82.0, null, null, 720, "STRAVA", null, null, null, null)
                .describePace();
    }
}
