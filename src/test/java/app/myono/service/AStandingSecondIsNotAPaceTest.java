package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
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
 * Un passo più lento di 15 minuti al chilometro non arriva al grafico: è un buco, come un secondo
 * da fermi.
 *
 * <p>Chiesto il 25/09 su una corsa a ripetute, con una linea che saliva fino a 60:00 nel mezzo di un
 * recupero: <i>«i picchi di questo tipo che incasinano il grafico vanno ignorati, non so da dove esca
 * visto che garmin non lo ha rilevato»</i>, e prima <i>«range del passo da 0 min/km a 15 min/km»</i>.
 * Da dove esce: fermo al recupero, l'orologio ha scritto per un secondo una velocità di tre decimi di
 * metro al secondo invece di zero, e il passo è mille diviso la velocità - 59:31. Sotto un decimo il
 * passo non si calcola (è il buco degli altri recuperi), sopra sì, e il controllo dei valori impossibili
 * lo lasciava passare fino a un'ora al chilometro.
 */
class AStandingSecondIsNotAPaceTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID WORKOUT = UUID.randomUUID();

    private static TelemetrySeries seriesOf(TelemetryMetric metric, Sample... samples) {
        ActivityService activities = mock(ActivityService.class);
        when(activities.requireOwned(WORKOUT, ATHLETE)).thenReturn(
                new Activity(WORKOUT, ATHLETE, Instant.parse("2026-09-25T15:00:00Z"), "RUNNING"));
        TelemetryQueryRepository telemetry = mock(TelemetryQueryRepository.class);
        when(telemetry.readSeries(eq(WORKOUT), eq(ATHLETE), any())).thenReturn(List.of(samples));
        return new TelemetryQueryService(telemetry, activities, new ConcurrentMapCacheManager())
                .series(WORKOUT, ATHLETE, metric);
    }

    @Test
    @DisplayName("59:31 in un recupero diventa un buco; 15:00 esatti restano, 15:01 no")
    void slowerThanFifteenMinutesIsAGap() {
        TelemetrySeries pace = seriesOf(TelemetryMetric.PACE,
                new Sample(0, 300.0), new Sample(1, 3_571.0), new Sample(2, 901.0),
                new Sample(3, 900.0), new Sample(4, null), new Sample(5, 320.0));

        assertThat(pace.values()).containsExactly(300.0, null, null, 900.0, null, 320.0);
        assertThat(pace.offsets()).containsExactly(0, 1, 2, 3, 4, 5);
    }

    @Test
    @DisplayName("un battito letto ogni tanto fra le righe della distanza arriva come le sue letture, senza i buchi (13/12)")
    void aSparseHeartRateIsItsReadings() {
        TelemetrySeries heart = seriesOf(TelemetryMetric.HEART_RATE,
                new Sample(0, 141.0), new Sample(5, null), new Sample(10, null), new Sample(15, null),
                new Sample(20, 150.0), new Sample(25, null), new Sample(30, null), new Sample(35, 158.0));

        assertThat(heart.values()).containsExactly(141.0, 150.0, 158.0);
        assertThat(heart.offsets()).containsExactly(0, 20, 35);
    }

    @Test
    @DisplayName("la regola è del passo: una potenza di 950 watt resta com'è")
    void onlyThePace() {
        TelemetrySeries power = seriesOf(TelemetryMetric.POWER, new Sample(0, 950.0), new Sample(1, 400.0));

        assertThat(power.values()).containsExactly(950.0, 400.0);
    }
}
