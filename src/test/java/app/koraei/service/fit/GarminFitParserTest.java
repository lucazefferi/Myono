package app.koraei.service.fit;


import app.koraei.dto.ParsedActivity;
import app.koraei.dto.ParsedSample;
import app.koraei.exception.FitParsingException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Parser tests against the generated fixtures (see {@code fixtures/generate_fixtures.py}).
 *
 * <p>The fixtures are synthetic on purpose: a real export carries a GPS track, and this repository
 * is public. They are also deterministic, so these assertions can check exact numbers.
 */
class GarminFitParserTest {

    private static final Path FIXTURES = Path.of("src/test/resources/fixtures");

    private final GarminFitParser parser = new GarminFitParser(500_000);

    @Test
    @DisplayName("reads the session summary and every telemetry sample")
    void parsesRunningActivity() {
        ParsedActivity activity = parser.parse(FIXTURES.resolve("running.fit"));

        assertThat(activity.sportType()).isEqualTo("RUNNING");
        assertThat(activity.distanceMeters()).isEqualTo(6000.0);
        assertThat(activity.durationSeconds()).isEqualTo(1800);
        assertThat(activity.avgHeartRate()).isEqualTo(155);
        assertThat(activity.maxHeartRate()).isEqualTo(178);
        assertThat(activity.avgPowerWatts()).isEqualTo(250);
        assertThat(activity.samples()).hasSize(1800);
    }

    @Test
    @DisplayName("derives pace from distance and time")
    void derivesAveragePace() {
        ParsedActivity activity = parser.parse(FIXTURES.resolve("running.fit"));

        // 1800 s over 6 km is 300 s/km — a five-minute kilometre.
        assertThat(activity.avgPaceSecondsPerKm()).isCloseTo(300.0, org.assertj.core.data.Offset.offset(1.0));
    }

    @Test
    @DisplayName("a missing metric becomes null rather than zero")
    void handlesMissingPowerMeter() {
        // Most watches have no power meter. That is ordinary data, not an error, and it must not
        // be recorded as "0 watts" — which would drag every average the athlete sees downwards.
        ParsedActivity activity = parser.parse(FIXTURES.resolve("cycling-no-power.fit"));

        assertThat(activity.sportType()).isEqualTo("CYCLING");
        assertThat(activity.avgPowerWatts()).isNull();
        assertThat(activity.samples()).hasSize(2700);
        assertThat(activity.samples()).allSatisfy(sample -> assertThat(sample.powerWatts()).isNull());
    }

    @Test
    @DisplayName("samples carry the metrics the charts need")
    void populatesSampleMetrics() {
        ParsedActivity activity = parser.parse(FIXTURES.resolve("running.fit"));

        ParsedSample midway = activity.samples().get(900);
        assertThat(midway.time()).isNotNull();
        assertThat(midway.heartRate()).isPositive();
        assertThat(midway.speedMs()).isPositive();
        assertThat(midway.paceSecKm()).isPositive();
        assertThat(midway.altitudeM()).isNotNull();
        assertThat(midway.distanceM()).isPositive();
    }

    @Test
    @DisplayName("unrecognised message types are ignored, not fatal")
    void ignoresUnknownMessages() {
        // running.fit contains a proprietary message the SDK has no profile for, mimicking what
        // real devices emit. Parsing must simply skip it.
        assertThat(parser.parse(FIXTURES.resolve("running.fit")).samples()).isNotEmpty();
    }

    @Test
    @DisplayName("a truncated file fails with our own exception, not an SDK error")
    void rejectsCorruptFile() {
        assertThatThrownBy(() -> parser.parse(FIXTURES.resolve("corrupt.fit")))
                .isInstanceOf(FitParsingException.class);
    }

    @Test
    @DisplayName("a file with more samples than allowed is refused")
    void enforcesSampleCap() {
        // The cap exists so a hostile or absurd file cannot exhaust memory (spec §7.7). Set well
        // below the fixture's 1800 samples to trigger it.
        GarminFitParser strictParser = new GarminFitParser(100);

        assertThatThrownBy(() -> strictParser.parse(FIXTURES.resolve("running.fit")))
                .isInstanceOf(FitParsingException.class)
                .hasMessageContaining("limit");
    }
}
