package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;

import app.hybrx.dto.ActivityDetail;
import app.hybrx.dto.ActivityLaps;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.ActivityQueryService;
import app.hybrx.service.ActivityService;
import app.hybrx.service.DashboardService;
import app.hybrx.service.TelemetryQueryService;
import app.hybrx.service.strava.StravaCharts;

/**
 * La pagina di un'attività senza grafici li chiede a Strava, e dice che stanno arrivando.
 *
 * <p>La corsa del 25/09 era arrivata da Strava la mattina, prima che i grafici da Strava esistessero:
 * <i>«l'attività è di oggi perché dice che i grafici non sono disponibili?»</i>. Per le attività
 * nuove li chiede l'import; per quelle di prima li chiede la pagina, la prima volta che si apre. Il
 * controller vero, perché la domanda è se la pagina chiede: una prova che mettesse
 * {@code chartsFromStrava} nel modello a mano sarebbe verde anche con il controller muto.
 */
class TheActivityPageAsksStravaForItsChartsTest {

    private final UUID athlete = UUID.randomUUID();
    private final UUID id = UUID.randomUUID();
    private final ActivityQueryService queries = mock(ActivityQueryService.class);
    private final TelemetryQueryService telemetry = mock(TelemetryQueryService.class);
    private final StravaCharts strava = mock(StravaCharts.class);

    private ExtendedModelMap open(boolean samples) {
        CurrentUserProvider users = mock(CurrentUserProvider.class);
        when(users.get()).thenReturn(new CurrentUser(athlete, "a@example.com", "A", null));
        when(queries.detail(id, athlete)).thenReturn(new ActivityDetail(id,
                Instant.parse("2026-09-25T09:35:00Z"), "RUNNING", null, 1739, 6010.0, 289.3, 158, null, null,
                null, List.of(), "STRAVA", "15893022411", 1739, false, null, null, null, false, null));
        when(telemetry.hasDetailedData(id, athlete)).thenReturn(samples);
        when(queries.laps(id, athlete)).thenReturn(new ActivityLaps(List.of()));
        when(strava.askFor(any(), any())).thenReturn(StravaCharts.Asked.COMING);
        ExtendedModelMap model = new ExtendedModelMap();
        new ActivityController(queries, mock(ActivityService.class), mock(DashboardService.class),
                telemetry, users, strava).detail(id, model);
        return model;
    }

    @Test
    @DisplayName("senza grafici, la pagina li chiede a Strava e passa la risposta alla carta")
    void withoutChartsThePageAsks() {
        ExtendedModelMap model = open(false);

        verify(strava).askFor(any(), any());
        assertThat(model.get("chartsFromStrava")).isEqualTo(StravaCharts.Asked.COMING);
    }

    @Test
    @DisplayName("con i grafici non chiede niente a nessuno")
    void withChartsNothingIsAsked() {
        ExtendedModelMap model = open(true);

        verify(strava, never()).askFor(any(), any());
        assertThat(model.containsAttribute("chartsFromStrava")).isFalse();
    }
}
