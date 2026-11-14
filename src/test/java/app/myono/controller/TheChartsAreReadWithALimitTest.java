package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.TelemetryQueryService;
import app.myono.util.RateLimiter;

/**
 * I grafici di un allenamento si leggono al più {@link TelemetryRestController#READS_PER_MINUTE} volte al minuto per
 * atleta (14/11): ogni lettura sono fino a nove query sulla tabella dei campioni, e senza un tetto uno script con la
 * sessione la teneva occupata per tutti.
 */
class TheChartsAreReadWithALimitTest {

    @Test
    @DisplayName("oltre le letture del minuto la risposta è 429, e il database non si tocca")
    void pastTheMinuteItIsRefused() {
        UUID athlete = UUID.randomUUID();
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(athlete, "a@b.c", "A", Role.USER));
        TelemetryQueryService telemetry = mock(TelemetryQueryService.class);
        TelemetryRestController controller = new TelemetryRestController(telemetry, current, new RateLimiter());
        UUID workout = UUID.randomUUID();

        for (int i = 0; i < TelemetryRestController.READS_PER_MINUTE; i++) {
            assertThat(controller.telemetry(workout, "hr").getStatusCode().value()).isEqualTo(200);
        }
        verify(telemetry, times(TelemetryRestController.READS_PER_MINUTE)).series(any(), any(), any());

        var refused = controller.telemetry(workout, "hr");

        assertThat(refused.getStatusCode().value()).isEqualTo(429);
        assertThat(refused.getHeaders().getFirst("Retry-After")).isEqualTo("60");
        verify(telemetry, times(TelemetryRestController.READS_PER_MINUTE)).series(any(), any(), any());
    }
}
