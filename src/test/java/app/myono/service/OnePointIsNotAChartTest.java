package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;

import app.myono.dto.TelemetrySeries;
import app.myono.model.Activity;
import app.myono.model.TelemetryMetric;
import app.myono.repository.TelemetryQueryRepository;
import app.myono.repository.TelemetryQueryRepository.Sample;

/**
 * A series with one reading is not a chart (17/12, Luca with the charts of a run from Salute: the pace an empty frame with
 * «17:30» under it). Garmin writes the distance of a run to the phone's store as one block for the whole workout, so its pace
 * is one point in the middle, which draws no line; the page drops the box of a series with no values.
 */
class OnePointIsNotAChartTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID WORKOUT = UUID.randomUUID();

    private static TelemetrySeries seriesOf(TelemetryMetric metric, List<Sample> samples) {
        ActivityService activities = mock(ActivityService.class);
        when(activities.requireOwned(WORKOUT, ATHLETE)).thenReturn(
                new Activity(WORKOUT, ATHLETE, Instant.parse("2026-12-17T15:00:00Z"), "RUNNING"));
        TelemetryQueryRepository telemetry = mock(TelemetryQueryRepository.class);
        when(telemetry.readSeries(eq(WORKOUT), eq(ATHLETE), any())).thenReturn(samples);
        return new TelemetryQueryService(telemetry, activities, new ConcurrentMapCacheManager())
                .series(WORKOUT, ATHLETE, metric);
    }

    private static List<Sample> oneIn(int rows, int at, double value) {
        List<Sample> samples = new ArrayList<>();
        for (int i = 0; i < rows; i++) {
            samples.add(new Sample(i * 5, i == at ? value : null));
        }
        return samples;
    }

    @Test
    @DisplayName("il passo di un blocco solo, a metà corsa, non è un grafico: la serie arriva vuota")
    void onePaceIsNoChart() {
        TelemetrySeries pace = seriesOf(TelemetryMetric.PACE, oneIn(420, 210, 345.0));
        assertThat(pace.values()).isEmpty();
        assertThat(pace.offsets()).isEmpty();
    }

    @Test
    @DisplayName("due blocchi sono una linea, e restano")
    void twoPointsAreALine() {
        List<Sample> samples = oneIn(420, 90, 172.0);
        samples.set(270, new Sample(270 * 5, 168.0));
        TelemetrySeries heart = seriesOf(TelemetryMetric.HEART_RATE, samples);
        assertThat(heart.values()).containsExactly(172.0, 168.0);
    }
}
