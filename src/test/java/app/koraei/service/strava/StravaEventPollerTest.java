package app.koraei.service.strava;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.koraei.repository.StravaEventQueue;

/**
 * The queue that replaced an in-memory executor, and why the difference matters.
 *
 * <p>Asked as an analysis first: <i>"cento utenti finiscono di allenarsi e Strava chiama il nostro
 * endpoint, cosa succede? Non sarebbe meglio una coda?"</i> The application never slowed down — the
 * webhook only wrote a row and answered — but the import did not survive the burst. Two threads and
 * a queue of eight is ten events in flight; the eleventh was rejected and dropped, <em>after</em> its
 * deduplication key had been written, so Strava's own retry was recognised as a duplicate and thrown
 * away as well. Ninety workouts of a hundred, gone with a warning in a log nobody reads.
 *
 * <p>What is held here is the behaviour that makes the queue a queue: a failure is retried later
 * rather than lost, the wait grows, and a job that can never succeed is settled instead of retried
 * for ever.
 */
class StravaEventPollerTest {

    private final StravaEventQueue queue = mock(StravaEventQueue.class);
    private final StravaSyncService sync = mock(StravaSyncService.class);
    private final StravaEventPoller poller = new StravaEventPoller(queue, sync, (short) 4);

    private static StravaEventQueue.QueuedEvent event(short attempts) {
        return new StravaEventQueue.QueuedEvent("key-1", 777L, 12345L, "create", attempts);
    }

    @Test
    @DisplayName("an imported event is settled, and the receipt is kept")
    void successIsMarkedDone() {
        when(queue.claim(anyInt())).thenReturn(List.of(event((short) 1)));

        poller.drain();

        verify(sync).importQueued(777L, 12345L, "create");
        verify(queue).done("key-1");
        verify(queue, never()).retryLater(anyString(), any(), anyString());
    }

    @Test
    @DisplayName("a failure waits longer each time instead of being dropped")
    void failureIsRetriedWithABackoff() {
        when(queue.claim(anyInt())).thenReturn(List.of(event((short) 2)));
        doThrow(new IllegalArgumentException("Strava said 429"))
                .when(sync).importQueued(anyLong(), anyLong(), anyString());

        poller.drain();

        ArgumentCaptor<Duration> wait = ArgumentCaptor.forClass(Duration.class);
        verify(queue).retryLater(eq("key-1"), wait.capture(), anyString());
        // Il quadrato dei tentativi: un minuto, quattro, nove. Cresce in fretta senza arrivare a ore,
        // che su un allenamento appena finito sarebbe troppo - e lascia respirare il limite di
        // Strava, cento chiamate ogni quindici minuti.
        assertThat(wait.getValue()).isEqualTo(Duration.ofMinutes(4));
        verify(queue, never()).done(anyString());
        verify(queue, never()).giveUp(anyString(), anyString());
    }

    @Test
    @DisplayName("past the last attempt it is settled as failed, not retried for ever")
    void theLastAttemptGivesUp() {
        when(queue.claim(anyInt())).thenReturn(List.of(event((short) 4)));
        doThrow(new IllegalArgumentException("still broken"))
                .when(sync).importQueued(anyLong(), anyLong(), anyString());

        poller.drain();

        verify(queue).giveUp(eq("key-1"), anyString());
        verify(queue, never()).retryLater(anyString(), any(), anyString());
    }

    /** Disconnected between the event and now: there is nobody to import for, so stop. */
    @Test
    @DisplayName("an event whose connection is gone is settled rather than retried")
    void aVanishedConnectionIsNotRetried() {
        when(queue.claim(anyInt())).thenReturn(List.of(event((short) 1)));
        doThrow(new IllegalStateException("no Strava connection for this athlete"))
                .when(sync).importQueued(anyLong(), anyLong(), anyString());

        poller.drain();

        verify(queue).giveUp(eq("key-1"), anyString());
        verify(queue, never()).retryLater(anyString(), any(), anyString());
    }

    /**
     * The two lines of SQL the whole thing rests on.
     *
     * <p>{@code FOR UPDATE SKIP LOCKED} is what turns a table into a queue: each worker locks what
     * it takes and steps over what another already holds, so several workers — threads today,
     * separate instances tomorrow — share one queue with no coordination and no risk of importing
     * the same activity twice. And the attempt is counted while claiming, in the same statement, so
     * a process that dies mid-import cannot leave a row that is retried for ever.
     */
    @Test
    @DisplayName("claiming is one statement, skips locked rows, and counts the attempt")
    void theClaimIsWhatMakesItAQueue() throws IOException {
        String sql = Files.readString(
                Path.of("src/main/java/app/koraei/repository/StravaEventQueue.java"),
                StandardCharsets.UTF_8);

        assertThat(sql)
                .contains("FOR UPDATE SKIP LOCKED")
                .contains("SET attempts = attempts + 1")
                .contains("WHERE status = 'PENDING' AND next_attempt_at <= now()");
        assertThat(sql)
                .as("only settled rows are ever purged: a PENDING row is work, not a receipt")
                .contains("DELETE FROM provider_events WHERE status <> 'PENDING' AND received_at < ?");
    }

    private static int anyInt() {
        return org.mockito.ArgumentMatchers.anyInt();
    }
}
