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
 * Luca, 21/12, on the cadence of a run from Salute: «a cadenza è sbagliata, ho un picco di 205 e in app il massimo è di 140».
 * From 17/12 to 21/12 the phone's pace and cadence were kept as one point per block of minutes: averages, diluted at the start
 * and the end. Those already stored are not served when the series is the phone's alone; a screenshot's lines still are.
 */
class ABlockOfMinutesIsNotAChartTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID WORKOUT = UUID.randomUUID();

    private static TelemetrySeries seriesOf(TelemetryMetric metric, boolean phoneAlone) {
        ActivityService activities = mock(ActivityService.class);
        when(activities.requireOwned(WORKOUT, ATHLETE)).thenReturn(
                new Activity(WORKOUT, ATHLETE, Instant.parse("2026-12-20T15:36:00Z"), "RUNNING"));
        TelemetryQueryRepository telemetry = mock(TelemetryQueryRepository.class);
        when(telemetry.isPhoneAlone(WORKOUT, ATHLETE)).thenReturn(phoneAlone);
        when(telemetry.readSeries(eq(WORKOUT), eq(ATHLETE), any())).thenReturn(blocks());
        return new TelemetryQueryService(telemetry, activities, new ConcurrentMapCacheManager())
                .series(WORKOUT, ATHLETE, metric);
    }

    /** Nine blocks of four minutes over a run read every five seconds: one value in the middle of each. */
    private static List<Sample> blocks() {
        List<Sample> samples = new ArrayList<>();
        for (int i = 0; i < 432; i++) {
            samples.add(new Sample(i * 5, i % 48 == 24 ? 150.0 + i % 7 : null));
        }
        return samples;
    }

    @Test
    @DisplayName("la cadenza e il passo a blocchi del solo telefono non si disegnano")
    void thePhonesBlocksAreNotServed() {
        assertThat(seriesOf(TelemetryMetric.CADENCE, true).values()).isEmpty();
        assertThat(seriesOf(TelemetryMetric.PACE, true).values()).isEmpty();
    }

    @Test
    @DisplayName("il battito del telefono resta, e una serie che non è del solo telefono pure")
    void theHeartAndTheOthersStay() {
        assertThat(seriesOf(TelemetryMetric.HEART_RATE, true).values()).hasSize(9);
        assertThat(seriesOf(TelemetryMetric.CADENCE, false).values()).hasSize(9);
    }
}
