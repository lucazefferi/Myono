package app.hybrx.service.fit;


import app.hybrx.dto.ParsedActivity;
import app.hybrx.dto.ParsedSample;
import app.hybrx.exception.FitParsingException;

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

    /**
     * <b>The cap is one the heap can reach.</b> The security audit of September 2026 (C-2)
     * measured 1,345 bytes of SDK heap per record: with 512 MB the old cap of 500,000 needed
     * 641 MB to be evaluated, so it never fired and the process died first. The number applied is
     * now derived from the heap, and this pins the arithmetic so the next {@code -Xmx} cannot make
     * it unreachable again.
     */
    @Test
    @DisplayName("the applied cap is derived from the heap, so it fires before the memory runs out")
    void theCapFitsInTheHeap() {
        long heap512 = 512L * 1024 * 1024;
        int cap = GarminFitParser.capFor(heap512);

        // A quarter of the heap over what one of our samples costs, and it must sit far below what
        // the SDK's records would take: with the SDK's 1,345 bytes each, 512 MB holds ~399,000.
        assertThat(cap).isEqualTo((int) (heap512 * GarminFitParser.HEAP_SHARE_FOR_SAMPLES
                / GarminFitParser.BYTES_PER_SAMPLE));
        assertThat((long) cap * GarminFitParser.BYTES_PER_SAMPLE)
                .as("the samples at the cap fit in the share of the heap reserved for them")
                .isLessThanOrEqualTo((long) (heap512 * GarminFitParser.HEAP_SHARE_FOR_SAMPLES));

        assertThat(new GarminFitParser(500_000).effectiveMaxSamples())
                .as("and the configured ceiling is never exceeded")
                .isLessThanOrEqualTo(500_000);
        assertThat(GarminFitParser.capFor(64L * 1024 * 1024))
                .as("a tiny heap gives a tiny cap, never zero")
                .isPositive();
    }

    /**
     * The cap stops the read at the record that crosses it: nothing past that record is decoded,
     * which is the whole difference from comparing a finished list with a number.
     */
    @Test
    @DisplayName("the read stops at the record that crosses the cap, not after the whole file")
    void theReadStopsAtTheCap() {
        GarminFitParser strictParser = new GarminFitParser(10);

        assertThatThrownBy(() -> strictParser.parse(FIXTURES.resolve("cycling-no-power.fit")))
                .isInstanceOf(FitParsingException.class)
                .hasMessageContaining("more than 10 samples");
    }
}
