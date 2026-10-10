package app.hybrx.service.strava;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import com.fasterxml.jackson.databind.json.JsonMapper;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.RequiresDocker;
import app.hybrx.dto.ActivityDetail;
import app.hybrx.dto.NewActivity;
import app.hybrx.dto.StravaConnection;
import app.hybrx.model.TelemetryMetric;
import app.hybrx.repository.ActivityRepository;
import app.hybrx.repository.ActivitySourceRepository;
import app.hybrx.repository.StravaConnectionRepository;
import app.hybrx.repository.StravaEventQueue;
import app.hybrx.repository.TelemetryQueryRepository;
import app.hybrx.service.ActivityService;
import app.hybrx.service.DashboardService;
import app.hybrx.service.TelemetryIntake;

/**
 * I grafici di un allenamento di Strava, sul database vero: chiesti una volta, scritti una volta.
 *
 * <p>SQL nuovo in tre posti - lo stato e il riarmo di una riga della coda, il lucchetto
 * dell'ingresso - e una query provata solo contro un mock non è provata. Qui Strava è finto, il resto
 * no: la coda, le fonti di un allenamento, l'ingresso delle serie e la lettura dei grafici.
 */
@SpringBootTest
@RequiresDocker
class TheStravaChartsLandOnceIT extends DatabaseIntegrationTestBase {

    private static final long ATHLETE_ON_STRAVA = 777L;
    private static final long OBJECT = 15_893_022_411L;

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ActivityService service;
    @Autowired private ActivityRepository activities;
    @Autowired private ActivitySourceRepository sources;
    @Autowired private StravaEventQueue queue;
    @Autowired private StravaConnectionRepository connections;
    @Autowired private TelemetryIntake intake;
    @Autowired private TelemetryQueryRepository telemetry;
    @Autowired private DashboardService dashboard;
    @Autowired private app.hybrx.repository.ActivityLapRepository laps;

    private final StravaClient client = mock(StravaClient.class);
    private StravaCharts charts;
    private UUID athlete;
    private UUID workout;
    private Instant start;

    @BeforeEach
    void aStravaRunWithoutCharts() throws Exception {
        jdbc.update("DELETE FROM provider_events");
        jdbc.update("DELETE FROM users");
        athlete = app.hybrx.ItUsers.insert(jdbc, "grafici");
        connections.save(UUID.randomUUID(), athlete, ATHLETE_ON_STRAVA, "cipher", "cipher",
                Instant.now().plusSeconds(3600));
        // Stamattina: dentro ai tredici mesi in cui i campioni si tengono.
        start = Instant.now().minus(2, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS);
        workout = service.createWithResult(athlete, new NewActivity(start, "RUNNING", 2183, 1739,
                6010.0, 158, 181, 289.3, 400, 562, 89, 12.0, 540, 41.3, Long.toString(OBJECT), "STRAVA"),
                null).activityId();
        charts = new StravaCharts(queue, connections, sources, activities, client, intake, dashboard, laps, event -> { });
        when(client.streams(anyString(), anyLong())).thenReturn(JsonMapper.builder().build().readTree("""
                {"time":{"data":[0,1,2]},
                 "heartrate":{"data":[141,143,146]},
                 "velocity_smooth":{"data":[3.3,3.4,3.5]},
                 "altitude":{"data":[120.2,120.4,120.9]}}
                """));
    }

    private ActivityDetail thePage() {
        return new ActivityDetail(workout, start, "RUNNING", null, 1739, 6010.0, 289.3, 158, null, null, null,
                List.of(), "STRAVA", Long.toString(OBJECT), 1739, false, null, null, null, false, null);
    }

    private StravaConnection connection() {
        return connections.findForUser(athlete).orElseThrow();
    }

    @Test
    @DisplayName("la pagina chiede una volta, il poller scarica, i grafici si leggono; la seconda volta non si scarica")
    void askedOnceWrittenOnce() {
        assertThat(charts.askFor(athlete, thePage())).isEqualTo(StravaCharts.Asked.COMING);
        assertThat(charts.askFor(athlete, thePage())).as("la stessa riga, non una seconda")
                .isEqualTo(StravaCharts.Asked.COMING);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM provider_events WHERE event_type = 'streams'",
                Integer.class)).isEqualTo(1);

        charts.fetch(connection(), () -> "token", OBJECT);

        assertThat(telemetry.hasSamples(workout, athlete)).isTrue();
        assertThat(telemetry.readSeries(workout, athlete, TelemetryMetric.HEART_RATE))
                .extracting(TelemetryQueryRepository.Sample::value).containsExactly(141.0, 143.0, 146.0);

        charts.fetch(connection(), () -> "token", OBJECT);
        verify(client, times(1)).streams(anyString(), anyLong());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM telemetry_samples WHERE activity_id = ?",
                Integer.class, workout)).as("una serie sola").isEqualTo(3);
    }

    @Test
    @DisplayName("una richiesta fallita si riarma dalla pagina; una fatta e vuota dice che Strava non li ha")
    void theQueueSaysWhereTheyAre() {
        charts.askFor(athlete, thePage());
        String key = jdbc.queryForObject("SELECT dedup_key FROM provider_events WHERE event_type = 'streams'",
                String.class);
        assertThat(queue.statusOf(key)).contains("PENDING");

        queue.giveUp(key, "429");
        assertThat(queue.statusOf(key)).contains("FAILED");
        assertThat(charts.askFor(athlete, thePage())).isEqualTo(StravaCharts.Asked.COMING);
        assertThat(queue.statusOf(key)).contains("PENDING");
        assertThat(jdbc.queryForObject("SELECT attempts FROM provider_events WHERE dedup_key = ?",
                Integer.class, key)).isZero();

        queue.done(key);
        assertThat(charts.askFor(athlete, thePage())).isEqualTo(StravaCharts.Asked.NONE);
        assertThat(queue.statusOf("nessuna-riga")).isEmpty();
    }

    @Test
    @DisplayName("un allenamento che ha gia' la sua serie non spende una chiamata a Strava")
    void aWorkoutWithItsSeriesSpendsNothing() {
        intake.accept(athlete, workout, start, 2183, List.of(new app.hybrx.dto.ParsedSample(
                start.plusSeconds(5), 150, null, null, null, null, null, null)));

        charts.askAfterImport(athlete, ATHLETE_ON_STRAVA, OBJECT, workout);
        charts.fetch(connection(), () -> "token", OBJECT);

        verify(client, never()).streams(anyString(), anyLong());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM provider_events WHERE event_type = 'streams'",
                Integer.class)).isZero();
    }
}
