package app.hybrx.service.strava;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.hybrx.dto.StravaConnection;
import app.hybrx.repository.ActivityRepository;
import app.hybrx.repository.StravaConnectionRepository;
import app.hybrx.repository.StravaEventQueue;
import app.hybrx.service.ActivityService;
import app.hybrx.service.DashboardService;
import app.hybrx.service.TrainingLoadCalculator;
import app.hybrx.service.UserService;
import app.hybrx.util.IdGenerator;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Webhook routing, which is where the Agreement's deletion obligation actually lives.
 *
 * <p>Deletions are the one class of event with no second chance: a workout removed from Strava
 * simply stops appearing in the list a later sync reads, so an ignored delete is permanent. These
 * tests exist to keep that path from quietly regressing into "only create is handled" again.
 */
class StravaSyncServiceTest {

    private static final long ATHLETE = 777L;
    private static final UUID USER = UUID.randomUUID();
    private static final UUID CONNECTION = UUID.randomUUID();

    private final StravaConnectionRepository connections = mock(StravaConnectionRepository.class);
    private final StravaEventQueue queue = mock(StravaEventQueue.class);
    private final ActivityService activityService = mock(ActivityService.class);
    private final StravaClient client = mock(StravaClient.class);
    private final DashboardService dashboard = mock(DashboardService.class);
    private final StravaCharts charts = mock(StravaCharts.class);
    private final app.hybrx.repository.ActivityLapRepository laps = mock(app.hybrx.repository.ActivityLapRepository.class);
    private final UserService users = mock(UserService.class);

    private StravaSyncService service;

    @BeforeEach
    void setUp() {
        // Runs submitted work on the calling thread, so an asynchronous import is observable here.
        service = new StravaSyncService(connections, queue, mock(ActivityRepository.class), activityService,
                client, mock(TokenCipher.class), mock(IdGenerator.class), Runnable::run,
                mock(TrainingLoadCalculator.class), users,
                mock(ApplicationEventPublisher.class), dashboard, directTransactions(), charts, laps);

        when(connections.findByAthleteId(ATHLETE)).thenReturn(Optional.of(connection()));
        when(queue.enqueue(anyString(), anyLong(), anyLong(), anyString())).thenReturn(true);
    }

    private static StravaConnection connection() {
        return new StravaConnection(CONNECTION, USER, ATHLETE, "cipher", "cipher",
                Instant.now().plusSeconds(3600), null, null, "CONNECTED", null);
    }

    /** A TransactionTemplate that simply runs the callback: no database in a unit test. */
    private static TransactionTemplate directTransactions() {
        TransactionTemplate template = mock(TransactionTemplate.class);
        when(template.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(new SimpleTransactionStatus());
        });
        return template;
    }

    /**
     * The charts of a workout travel in the same queue as its import (25/09): a {@code streams} row
     * is the charts' business, and must not become a second import of the workout.
     */
    @Test
    @DisplayName("a queued streams row fetches the charts, and imports nothing")
    void aStreamsRowFetchesTheCharts() {
        service.importQueued(ATHLETE, 12345, StravaCharts.STREAMS);

        verify(charts).fetch(any(), any(), eq(12345L));
        verifyNoInteractions(client);
        verify(activityService, never()).create(any(), any());
    }

    /**
     * A workout imported from Strava asks for its charts in the same breath: without it, only the
     * workouts somebody opens would ever get them.
     */
    @Test
    @DisplayName("an imported workout asks for its charts")
    void anImportAsksForTheCharts() throws Exception {
        UUID created = UUID.randomUUID();
        when(users.getProfile(USER)).thenReturn(mock(app.hybrx.dto.AthleteProfile.class));
        when(client.activity(any(), eq(12345L))).thenReturn(
                com.fasterxml.jackson.databind.json.JsonMapper.builder().build().readTree("""
                        {"id":12345,"athlete":{"id":777},"start_date":"2026-09-25T09:35:00Z",
                         "sport_type":"Run","elapsed_time":2183,"moving_time":1739,"distance":6010.0}
                        """));
        when(activityService.create(eq(USER), any())).thenReturn(created);

        service.importQueued(ATHLETE, 12345, "create");

        verify(charts).askAfterImport(USER, ATHLETE, 12345L, created);
    }

    /** The laps are in the detail the import downloads already: written with no call of their own. */
    @Test
    @DisplayName("an imported workout keeps its laps, from the detail already downloaded")
    void anImportKeepsItsLaps() throws Exception {
        UUID created = UUID.randomUUID();
        when(users.getProfile(USER)).thenReturn(mock(app.hybrx.dto.AthleteProfile.class));
        when(client.activity(any(), eq(12345L))).thenReturn(
                com.fasterxml.jackson.databind.json.JsonMapper.builder().build().readTree("""
                        {"id":12345,"athlete":{"id":777},"start_date":"2026-09-25T09:35:00Z",
                         "sport_type":"Run","elapsed_time":628,"moving_time":628,"distance":2000.0,
                         "laps":[{"lap_index":1,"elapsed_time":318,"distance":1000.0},
                                 {"lap_index":2,"elapsed_time":310,"distance":1000.0}]}
                        """));
        when(activityService.create(eq(USER), any())).thenReturn(created);

        service.importQueued(ATHLETE, 12345, "create");

        verify(laps).writeIfNone(USER, created, "STRAVA", java.util.List.of(
                new app.hybrx.dto.ActivityLap(1, 318, 1000.0), new app.hybrx.dto.ActivityLap(2, 310, 1000.0)));
    }

    /**
     * A deletion is queued, not executed inside the request: the poller confirms it against the
     * API first (security audit of September 2026, A-1).
     */
    @Test
    @DisplayName("a delete event is queued, and nothing is deleted inside the request")
    void deletionIsQueued() {
        service.acceptWebhook(ATHLETE, 12345, "activity", "delete", 1, false);

        verify(queue).enqueue(anyString(), eq(ATHLETE), eq(12345L), eq("delete"));
        verify(activityService, never()).deleteFromSource(any(), anyString(), anyString());
        verifyNoInteractions(client);
    }

    @Test
    @DisplayName("a queued delete removes our copy once Strava answers 404 for the activity")
    void confirmedDeletionRemovesOurCopy() {
        when(client.activity(any(), eq(12345L))).thenThrow(
                org.springframework.web.client.HttpClientErrorException.NotFound.create(
                        org.springframework.http.HttpStatus.NOT_FOUND, "gone", null, null, null));

        service.importQueued(ATHLETE, 12345, "delete");

        verify(activityService).deleteFromSource(USER, "STRAVA", "12345");
    }

    @Test
    @DisplayName("a queued delete for an activity Strava still serves deletes nothing")
    void unconfirmedDeletionDeletesNothing() {
        when(client.activity(any(), eq(12345L))).thenReturn(
                com.fasterxml.jackson.databind.json.JsonMapper.builder().build().createObjectNode());

        service.importQueued(ATHLETE, 12345, "delete");

        verify(activityService, never()).deleteFromSource(any(), anyString(), anyString());
    }

    /** Strava sends deletions for workouts we may never have imported; that is not a failure. */
    @Test
    @DisplayName("deleting something we never had is a no-op, not an error")
    void deletionOfSomethingUnknownIsHarmless() {
        when(client.activity(any(), eq(12345L))).thenThrow(
                org.springframework.web.client.HttpClientErrorException.NotFound.create(
                        org.springframework.http.HttpStatus.NOT_FOUND, "gone", null, null, null));
        when(activityService.deleteFromSource(USER, "STRAVA", "12345")).thenReturn(false);

        service.importQueued(ATHLETE, 12345, "delete");

        verify(dashboard, never()).invalidate(any());
    }

    /**
     * Creating and updating are queued, not done inside Strava's request.
     *
     * <p>Questo metodo gira dentro alla chiamata HTTP di Strava, e tutto cio' che fa e' tempo che
     * Strava passa ad aspettare un 200. Prima la lettura veniva passata a un executor in memoria da
     * due thread e coda otto: oltre il decimo evento veniva rifiutata e scartata, dopo che la chiave
     * di deduplica era gia' scritta - quindi anche il rinvio di Strava spariva come doppione. Cento
     * atleti insieme perdevano una novantina di allenamenti, in silenzio.
     */
    @Test
    @DisplayName("an update is written to the queue instead of fetched inside the request")
    void updateIsQueued() {
        service.acceptWebhook(ATHLETE, 12345, "activity", "update", 1, false);

        verify(queue).enqueue(anyString(), eq(ATHLETE), eq(12345L), eq("update"));
        // Niente rete e niente scritture qui dentro: il lavoro e' una riga in una tabella.
        verifyNoInteractions(client);
        verify(activityService, never()).deleteFromSource(any(), anyString(), anyString());
    }

    /**
     * And when the poller picks it up, the copy is replaced rather than patched.
     *
     * <p>La lettura da Strava fallisce qui, perche' in un test unitario non c'e' nessun Strava: il
     * punto e' proprio l'ordine. La cancellazione avviene PRIMA della lettura, quindi un aggiornamento
     * non puo' lasciare la vecchia copia accanto alla nuova nemmeno se la lettura va male.
     */
    @Test
    @DisplayName("importing an update deletes our copy before re-reading it")
    void importedUpdateReplacesOurCopy() {
        try {
            service.importQueued(ATHLETE, 12345, "update");
        } catch (RuntimeException noStravaHere) {
            // atteso: il client e' un mock senza risposte
        }

        verify(activityService).deleteFromSource(USER, "STRAVA", "12345");
    }

    /** A revocation is queued too, and confirmed by the API before anything is forgotten. */
    @Test
    @DisplayName("a revocation event is queued, and nothing is forgotten inside the request")
    void withdrawnAuthorizationIsQueued() {
        service.acceptWebhook(ATHLETE, ATHLETE, "athlete", "update", 1, true);

        verify(queue).enqueue(anyString(), eq(ATHLETE), eq(ATHLETE), eq(StravaSyncService.DEAUTHORIZE));
        verify(connections, never()).delete(any());
        verifyNoInteractions(client);
    }

    @Test
    @DisplayName("a queued revocation deletes everything once the token no longer works, like Disconnect")
    void confirmedRevocationForgetsTheAthlete() {
        when(client.activities(any(), any())).thenThrow(
                org.springframework.web.client.HttpClientErrorException.Unauthorized.create(
                        org.springframework.http.HttpStatus.UNAUTHORIZED, "revoked", null, null, null));

        service.importQueued(ATHLETE, ATHLETE, StravaSyncService.DEAUTHORIZE);

        verify(activityService).deleteAllFromSource(USER, "STRAVA");
        verify(connections).forgetEvents(ATHLETE);
        verify(connections).delete(USER);
        verify(dashboard).invalidate(USER);
    }

    @Test
    @DisplayName("a queued revocation while the token still works forgets nothing")
    void unconfirmedRevocationForgetsNothing() {
        when(client.activities(any(), any())).thenReturn(java.util.List.of());

        service.importQueued(ATHLETE, ATHLETE, StravaSyncService.DEAUTHORIZE);

        verify(activityService, never()).deleteAllFromSource(any(), anyString());
        verify(connections, never()).delete(any());
    }

    /** Weight, profile picture, anything else — an athlete update is not a revocation. */
    @Test
    @DisplayName("an ordinary athlete update deletes nothing")
    void ordinaryAthleteUpdateDeletesNothing() {
        service.acceptWebhook(ATHLETE, ATHLETE, "athlete", "update", 1, false);

        verify(activityService, never()).deleteAllFromSource(any(), anyString());
        verify(connections, never()).delete(any());
    }

    /**
     * The callback is public and unsigned, so an owner id nobody recognises must touch nothing at
     * all — not even the dedup table, which would otherwise be a free write for any caller.
     */
    @Test
    @DisplayName("an unknown athlete id is ignored before anything is written")
    void unknownAthleteWritesNothing() {
        when(connections.findByAthleteId(999L)).thenReturn(Optional.empty());

        service.acceptWebhook(999L, 12345, "activity", "delete", 1, false);

        verify(queue, never()).enqueue(anyString(), anyLong(), anyLong(), anyString());
        verifyNoInteractions(activityService);
    }

    /** Strava does not promise exactly-once delivery, so a repeat must not be queued twice. */
    @Test
    @DisplayName("a duplicate event is dropped")
    void duplicateEventIsDropped() {
        when(queue.enqueue(anyString(), eq(ATHLETE), anyLong(), anyString())).thenReturn(false);

        service.acceptWebhook(ATHLETE, 12345, "activity", "delete", 1, false);

        verifyNoInteractions(activityService);
        verify(queue, never()).done(anyString());
    }
}
