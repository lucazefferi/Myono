package app.koraei.service.strava;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.koraei.dto.StravaConnection;
import app.koraei.repository.ActivityRepository;
import app.koraei.repository.StravaConnectionRepository;
import app.koraei.repository.StravaEventQueue;
import app.koraei.service.ActivityService;
import app.koraei.service.DashboardService;
import app.koraei.service.TrainingLoadCalculator;
import app.koraei.service.UserService;
import app.koraei.util.IdGenerator;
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

    private StravaSyncService service;

    @BeforeEach
    void setUp() {
        // Runs submitted work on the calling thread, so an asynchronous import is observable here.
        service = new StravaSyncService(connections, queue, mock(ActivityRepository.class), activityService,
                client, mock(TokenCipher.class), mock(IdGenerator.class), Runnable::run,
                mock(TrainingLoadCalculator.class), mock(UserService.class),
                mock(ApplicationEventPublisher.class), dashboard, directTransactions());

        when(connections.findByAthleteId(ATHLETE)).thenReturn(Optional.of(connection()));
        when(queue.enqueue(anyString(), anyLong(), anyLong(), anyString())).thenReturn(true);
    }

    private static StravaConnection connection() {
        return new StravaConnection(CONNECTION, USER, ATHLETE, "cipher", "cipher",
                Instant.now().plusSeconds(3600), null, null, 0, null, "CONNECTED", null);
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

    @Test
    @DisplayName("a deleted Strava activity is deleted here too")
    void deletionRemovesOurCopy() {
        service.acceptWebhook(ATHLETE, 12345, "activity", "delete", 1, false);

        verify(activityService).deleteFromSource(USER, "STRAVA", "12345");
        verifyNoInteractions(client); // nothing to fetch: the activity is gone on their side
    }

    /** Strava sends deletions for workouts we may never have imported; that is not a failure. */
    @Test
    @DisplayName("deleting something we never had is a no-op, not an error")
    void deletionOfSomethingUnknownIsHarmless() {
        when(activityService.deleteFromSource(USER, "STRAVA", "12345")).thenReturn(false);

        service.acceptWebhook(ATHLETE, 12345, "activity", "delete", 1, false);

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

    @Test
    @DisplayName("revoking access on Strava deletes everything, exactly like Disconnect")
    void withdrawnAuthorizationForgetsTheAthlete() {
        service.acceptWebhook(ATHLETE, ATHLETE, "athlete", "update", 1, true);

        verify(activityService).deleteAllFromSource(USER, "STRAVA");
        verify(connections).forgetEvents(ATHLETE);
        verify(connections).delete(USER);
        verify(dashboard).invalidate(USER);
        // Already revoked on Strava's side; calling revoke again would only produce a 401.
        verifyNoInteractions(client);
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

    /** Strava does not promise exactly-once delivery, so a repeat must not act twice. */
    @Test
    @DisplayName("a duplicate event is dropped")
    void duplicateEventIsDropped() {
        when(queue.enqueue(anyString(), eq(ATHLETE), anyLong(), anyString())).thenReturn(false);

        service.acceptWebhook(ATHLETE, 12345, "activity", "delete", 1, false);

        verifyNoInteractions(activityService);
    }
}
