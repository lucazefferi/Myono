package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.cache.annotation.EnableCaching;

import app.myono.config.CacheConfig;
import app.myono.model.TelemetryMetric;
import app.myono.repository.TelemetryQueryRepository;

/**
 * Dopo «azzera i dati», o dopo la cancellazione di un'attività, il grafico non torna dalla memoria.
 *
 * <p><b>Scan S-137.</b> La serie di un'attività sta in una cache per ventiquattr'ore dall'ultimo
 * accesso, e niente la toglieva: azzerati i dati, con la scheda dell'attività aperta, la stessa
 * richiesta restituiva ancora 1.200 punti su 0 righe nel database. Qui con la cache vera, quella
 * della configurazione, e il servizio vero dietro al suo proxy.
 */
class AnErasedChartIsNotServedFromMemoryTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID ACTIVITY = UUID.randomUUID();
    private static final UUID ANOTHER = UUID.randomUUID();

    static final TelemetryQueryRepository TELEMETRY = mock(TelemetryQueryRepository.class);

    @Configuration
    @EnableCaching
    @Import(CacheConfig.class)
    static class Charts {
        @Bean
        TelemetryQueryService telemetryQueryService(org.springframework.cache.CacheManager caches) {
            return new TelemetryQueryService(TELEMETRY, mock(ActivityService.class), caches);
        }
    }

    private static List<TelemetryQueryRepository.Sample> readings(int count) {
        return java.util.stream.IntStream.range(0, count)
                .mapToObj(second -> new TelemetryQueryRepository.Sample(second, 140.0))
                .toList();
    }

    @Test
    @DisplayName("azzerati i dati, la serie si rilegge dal database; cancellata un'attività, solo quella")
    void theChartIsReadAgainAfterAnErasure() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(Charts.class)) {
            TelemetryQueryService charts = context.getBean(TelemetryQueryService.class);
            when(TELEMETRY.readSeries(any(), eq(ATHLETE), any())).thenReturn(readings(600));
            assertThat(charts.series(ACTIVITY, ATHLETE, TelemetryMetric.HEART_RATE).offsets()).hasSize(600);
            assertThat(charts.series(ANOTHER, ATHLETE, TelemetryMetric.HEART_RATE).offsets()).hasSize(600);

            when(TELEMETRY.readSeries(any(), eq(ATHLETE), any())).thenReturn(List.of());
            charts.forget(ATHLETE, ACTIVITY);

            assertThat(charts.series(ACTIVITY, ATHLETE, TelemetryMetric.HEART_RATE).offsets())
                    .as("l'attività cancellata").isEmpty();
            assertThat(charts.series(ANOTHER, ATHLETE, TelemetryMetric.HEART_RATE).offsets())
                    .as("l'altra resta in memoria").hasSize(600);

            charts.forget(ATHLETE);

            assertThat(charts.series(ANOTHER, ATHLETE, TelemetryMetric.HEART_RATE).offsets())
                    .as("dopo l'azzeramento, niente").isEmpty();
        }
    }
}
