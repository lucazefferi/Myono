package app.hybrx.service.strava;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;

import com.fasterxml.jackson.databind.json.JsonMapper;

import app.hybrx.dto.ActivityDetail;
import app.hybrx.dto.StravaConnection;
import app.hybrx.model.Activity;
import app.hybrx.repository.ActivityRepository;
import app.hybrx.repository.ActivitySourceRepository;
import app.hybrx.repository.StravaConnectionRepository;
import app.hybrx.repository.StravaEventQueue;
import app.hybrx.service.DashboardService;
import app.hybrx.service.TelemetryIntake;

/**
 * I grafici da Strava: chiesti dopo l'import, scaricati dal poller, e chiesti anche dalla pagina di
 * un'attività importata prima.
 *
 * <p>Chiesto il 25/09 guardando la corsa del mattino, arrivata da Strava senza grafici: <i>«se strava
 * manda dati telemetrici prendili assolutamente»</i>. Una chiamata in più a Strava per attività, sulla
 * quota che l'applicazione divide fra tutti gli atleti: per questo passa dalla coda che c'è già, con i
 * suoi tempi e la sua attesa sui 429, e si fa solo quando l'allenamento non ha già le sue serie.
 */
class StravaChartsTest {

    private static final long ATHLETE = 777L;
    private static final long OBJECT = 15_893_022_411L;
    private static final UUID USER = UUID.randomUUID();
    private static final UUID WORKOUT = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-09-25T15:00:00Z");
    private static final Instant THIS_MORNING = Instant.parse("2026-09-25T09:35:00Z");

    private final StravaEventQueue queue = mock(StravaEventQueue.class);
    private final StravaConnectionRepository connections = mock(StravaConnectionRepository.class);
    private final ActivitySourceRepository sources = mock(ActivitySourceRepository.class);
    private final ActivityRepository activities = mock(ActivityRepository.class);
    private final StravaClient client = mock(StravaClient.class);
    private final TelemetryIntake intake = mock(TelemetryIntake.class);
    private final DashboardService dashboard = mock(DashboardService.class);
    private final app.hybrx.repository.ActivityLapRepository laps = mock(app.hybrx.repository.ActivityLapRepository.class);
    private final StravaCharts charts = new StravaCharts(queue, connections, sources, activities,
            client, intake, dashboard, laps, event -> { }, Clock.fixed(NOW, ZoneOffset.UTC));

    private static StravaConnection connection() {
        return new StravaConnection(UUID.randomUUID(), USER, ATHLETE, "cipher", "cipher",
                NOW.plusSeconds(3600), null, null, "CONNECTED", null);
    }

    private static ActivityDetail fromStrava(Instant startedAt) {
        return new ActivityDetail(WORKOUT, startedAt, "RUNNING", null, 1739, 6010.0, 289.3, 158, null, null,
                null, List.of(), "STRAVA", Long.toString(OBJECT), 1739, false, null, null, null,
                false, null);
    }

    @Test
    @DisplayName("dopo l'import, un allenamento senza serie le chiede a Strava; uno che le ha, no")
    void afterAnImportTheSeriesAreAskedForOnce() {
        when(intake.needsSeries(USER, WORKOUT)).thenReturn(true);
        charts.askAfterImport(USER, ATHLETE, OBJECT, WORKOUT);
        verify(queue).enqueue(anyString(), eq(ATHLETE), eq(OBJECT), eq(StravaCharts.STREAMS));

        UUID withSeries = UUID.randomUUID();
        when(intake.needsSeries(USER, withSeries)).thenReturn(false);
        charts.askAfterImport(USER, ATHLETE, 42L, withSeries);
        verify(queue, never()).enqueue(anyString(), anyLong(), eq(42L), anyString());
    }

    @Test
    @DisplayName("il poller scarica i flussi e li passa all'ingresso delle serie, con l'inizio e la durata dell'allenamento")
    void thePollerFetchesAndHandsThemIn() throws Exception {
        Activity workout = mock(Activity.class);
        when(workout.getStartTime()).thenReturn(THIS_MORNING);
        when(workout.getDurationSeconds()).thenReturn(2183);
        when(sources.findActivityId(USER, "STRAVA", Long.toString(OBJECT))).thenReturn(Optional.of(WORKOUT));
        when(intake.needsSeries(USER, WORKOUT)).thenReturn(true);
        when(activities.findByIdAndUserId(WORKOUT, USER)).thenReturn(Optional.of(workout));
        when(client.streams("token", OBJECT)).thenReturn(JsonMapper.builder().build().readTree(
                "{\"time\":{\"data\":[0,1]},\"heartrate\":{\"data\":[140,141]}}"));
        when(intake.accept(eq(USER), eq(WORKOUT), eq(THIS_MORNING), eq(2183), any()))
                .thenReturn(new TelemetryIntake.Result(TelemetryIntake.Outcome.WRITTEN, 2));

        charts.fetch(connection(), () -> "token", OBJECT);

        verify(intake).accept(eq(USER), eq(WORKOUT), eq(THIS_MORNING), eq(2183),
                org.mockito.ArgumentMatchers.argThat(samples -> samples.size() == 2
                        && samples.get(1).heartRate() == 141
                        && samples.get(1).time().equals(THIS_MORNING.plusSeconds(1))));
        verify(dashboard).invalidate(USER);
    }

    @Test
    @DisplayName("un allenamento gia' con le sue serie, o sparito, non spende una chiamata a Strava")
    void nothingToFetchSpendsNothing() {
        when(sources.findActivityId(USER, "STRAVA", Long.toString(OBJECT))).thenReturn(Optional.empty());
        charts.fetch(connection(), () -> "token", OBJECT);

        when(sources.findActivityId(USER, "STRAVA", Long.toString(OBJECT))).thenReturn(Optional.of(WORKOUT));
        when(intake.needsSeries(USER, WORKOUT)).thenReturn(false);
        charts.fetch(connection(), () -> "token", OBJECT);

        verifyNoInteractions(client);
    }

    @Test
    @DisplayName("Strava che risponde 404 sui flussi non e' un errore da riprovare: non li ha")
    void noStreamsIsNotAFailure() {
        Activity workout = mock(Activity.class);
        when(workout.getStartTime()).thenReturn(THIS_MORNING);
        when(sources.findActivityId(USER, "STRAVA", Long.toString(OBJECT))).thenReturn(Optional.of(WORKOUT));
        when(intake.needsSeries(USER, WORKOUT)).thenReturn(true);
        when(activities.findByIdAndUserId(WORKOUT, USER)).thenReturn(Optional.of(workout));
        when(client.streams("token", OBJECT)).thenThrow(
                HttpClientErrorException.create(HttpStatus.NOT_FOUND, "no streams", null, null, null));

        charts.fetch(connection(), () -> "token", OBJECT);

        verify(intake, never()).accept(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("dalla pagina: la prima volta si chiedono, e intanto stanno arrivando")
    void thePageAsksOnce() {
        when(connections.findForUser(USER)).thenReturn(Optional.of(connection()));
        when(queue.statusOf(anyString())).thenReturn(Optional.empty());

        assertThat(charts.askFor(USER, fromStrava(THIS_MORNING))).isEqualTo(StravaCharts.Asked.COMING);
        verify(queue).enqueue(anyString(), eq(ATHLETE), eq(OBJECT), eq(StravaCharts.STREAMS));
    }

    @Test
    @DisplayName("dalla pagina: in coda sono in arrivo, fatti e vuoti Strava non li ha, falliti si richiedono")
    void thePageSaysWhereTheyAre() {
        when(connections.findForUser(USER)).thenReturn(Optional.of(connection()));

        when(queue.statusOf(anyString())).thenReturn(Optional.of("PENDING"));
        assertThat(charts.askFor(USER, fromStrava(THIS_MORNING))).isEqualTo(StravaCharts.Asked.COMING);

        when(queue.statusOf(anyString())).thenReturn(Optional.of("DONE"));
        assertThat(charts.askFor(USER, fromStrava(THIS_MORNING))).isEqualTo(StravaCharts.Asked.NONE);

        when(queue.statusOf(anyString())).thenReturn(Optional.of("FAILED"));
        assertThat(charts.askFor(USER, fromStrava(THIS_MORNING))).isEqualTo(StravaCharts.Asked.COMING);
        verify(queue).rearm(anyString());
        verify(queue, never()).enqueue(anyString(), anyLong(), anyLong(), anyString());
    }

    @Test
    @DisplayName("non da Strava, piu' vecchia dei tredici mesi, o senza collegamento: la pagina non chiede niente")
    void thePageAsksOnlyWhenItMakesSense() {
        ActivityDetail typedIn = new ActivityDetail(WORKOUT, THIS_MORNING, "RUNNING", null, 1739, 6010.0,
                289.3, 158, null, null, null, List.of(), "SELF_REPORT", null, 1739, false, null, null,
                null, false, null);
        assertThat(charts.askFor(USER, typedIn)).isNull();

        // Tredici mesi e piu': la conservazione toglierebbe le serie appena scritte.
        assertThat(charts.askFor(USER, fromStrava(Instant.parse("2025-07-20T07:00:00Z")))).isNull();

        when(connections.findForUser(USER)).thenReturn(Optional.empty());
        assertThat(charts.askFor(USER, fromStrava(THIS_MORNING))).isNull();

        verifyNoInteractions(queue);
    }

    /**
     * I lap (25/09, «Hybrx non mostra i lap»): un allenamento importato prima che si leggessero li
     * chiede dalla pagina, una volta, e il poller li prende dal dettaglio dell'attività.
     */
    @Test
    @DisplayName("lap: la pagina li chiede una volta; con i lap gia' scritti non chiede niente")
    void thePageAsksForTheLapsOnce() {
        when(connections.findForUser(USER)).thenReturn(Optional.of(connection()));
        when(queue.statusOf(anyString())).thenReturn(Optional.empty());

        charts.askForLaps(USER, fromStrava(THIS_MORNING));
        verify(queue).enqueue(anyString(), eq(ATHLETE), eq(OBJECT), eq(StravaCharts.LAPS));

        when(laps.hasLaps(WORKOUT, USER)).thenReturn(true);
        charts.askForLaps(USER, fromStrava(THIS_MORNING));
        verify(queue).enqueue(anyString(), anyLong(), anyLong(), anyString());
    }

    @Test
    @DisplayName("lap: il poller scarica il dettaglio e scrive i suoi lap; un 404 non e' un errore")
    void thePollerKeepsTheLaps() throws Exception {
        when(sources.findActivityId(USER, "STRAVA", Long.toString(OBJECT))).thenReturn(Optional.of(WORKOUT));
        when(client.activity("token", OBJECT)).thenReturn(JsonMapper.builder().build().readTree("""
                {"id": 15893022411, "laps": [
                  {"lap_index": 1, "elapsed_time": 318, "distance": 1000.0},
                  {"lap_index": 2, "elapsed_time": 310, "distance": 1000.0},
                  {"lap_index": 3, "distance": 5.0}
                ]}
                """));

        charts.fetchLaps(connection(), () -> "token", OBJECT);

        verify(laps).writeIfNone(USER, WORKOUT, "STRAVA", List.of(
                new app.hybrx.dto.ActivityLap(1, 318, 1000.0), new app.hybrx.dto.ActivityLap(2, 310, 1000.0)));

        when(client.activity("token", OBJECT)).thenThrow(
                HttpClientErrorException.create(HttpStatus.NOT_FOUND, "Not Found", null, null, null));
        charts.fetchLaps(connection(), () -> "token", OBJECT);
    }
}
