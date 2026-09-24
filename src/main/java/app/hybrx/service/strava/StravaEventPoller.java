package app.hybrx.service.strava;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import app.hybrx.util.SlicedPurge;
import app.hybrx.repository.StravaEventQueue;

/**
 * Drains the queue of Strava events, one small batch at a time.
 *
 * <p>The webhook writes a row and answers 200; everything that needs the network happens here,
 * outside Strava's own request. Polling rather than reacting is the same simplification the .FIT
 * imports made: no broker, no in-memory state, and it survives a restart by construction — the row
 * is still PENDING and simply becomes due again.
 *
 * <p><b>The batch is small on purpose.</b> Strava's API allows a hundred calls every fifteen
 * minutes, so a hundred athletes finishing together cannot be imported in a hurry however the work
 * is queued: what a queue buys is that they are imported <em>eventually</em> instead of dropped.
 * Four every ten seconds is up to twenty-four events a minute - three hundred and sixty in fifteen,
 * well over that ceiling. So it is not the batch size that keeps a sustained burst under Strava's
 * limit: past about four minutes of a full queue Strava answers 429, and the growing wait below is
 * what absorbs it. (Strava is to be removed: {@code docs/lavoro/DA-FARE.md} §15.)
 *
 * <p>Failures wait longer each time: a minute, then four, then nine. Whatever is failing — a token
 * to refresh, Strava returning 429, our own database — is not helped by asking again immediately,
 * and the athlete loses nothing, because the row is still there.
 */
@Component
public class StravaEventPoller {

    private static final Logger log = LoggerFactory.getLogger(StravaEventPoller.class);

    /** Rows claimed per tick. See the class note: the ceiling is Strava's, not ours. */
    private static final int BATCH = 4;

    /** How long a settled row is kept, which is longer than Strava keeps resending an event. */
    private static final Duration KEEP_RECEIPTS_FOR = Duration.ofDays(7);

    private final StravaEventQueue queue;
    private final StravaSyncService sync;
    private final short maxAttempts;

    public StravaEventPoller(StravaEventQueue queue, StravaSyncService sync,
            @Value("${app.strava.event-max-attempts:4}") short maxAttempts) {
        this.queue = queue;
        this.sync = sync;
        this.maxAttempts = maxAttempts;
    }

    @Scheduled(fixedDelayString = "${app.strava.event-poll-interval-ms:10000}")
    public void drain() {
        List<StravaEventQueue.QueuedEvent> claimed = queue.claim(BATCH);
        for (StravaEventQueue.QueuedEvent event : claimed) {
            work(event);
        }
    }

    private void work(StravaEventQueue.QueuedEvent event) {
        try {
            sync.importQueued(event.athleteId(), event.objectId(), event.aspect());
            queue.done(event.dedupKey());
        } catch (IllegalStateException gone) {
            // La connessione non c'e' piu': l'atleta ha disconnesso fra l'evento e adesso. Non e'
            // un errore da riprovare, e' un lavoro che non ha piu' un destinatario.
            log.info("Dropping Strava event {}: {}", event.objectId(), gone.getMessage());
            queue.giveUp(event.dedupKey(), gone.getMessage());
        } catch (RuntimeException failure) {
            if (event.attempts() >= maxAttempts) {
                log.warn("Giving up on Strava event {} after {} attempts: {}",
                        event.objectId(), event.attempts(), failure.toString());
                queue.giveUp(event.dedupKey(), failure.toString());
                return;
            }
            // Un minuto, poi quattro, poi nove: il quadrato dei tentativi. Cresce in fretta senza
            // arrivare a ore, che su un allenamento appena finito sarebbe troppo.
            Duration wait = Duration.ofMinutes((long) event.attempts() * event.attempts());
            log.info("Strava event {} failed (attempt {}), retrying in {}: {}",
                    event.objectId(), event.attempts(), wait, failure.toString());
            queue.retryLater(event.dedupKey(), wait, failure.toString());
        }
    }

    /**
     * Drops receipts nobody can use any more.
     *
     * <p>Only settled rows: a PENDING row is work, and work is never removed by age. Daily rather
     * than on every tick, because it is a housekeeping delete over a small table.
     */
    @Scheduled(cron = "${app.strava.event-purge-cron:0 40 3 * * *}")
    public void purgeOldReceipts() {
        Instant cutoff = Instant.now().minus(KEEP_RECEIPTS_FOR);
        int gone = SlicedPurge.run(limit -> queue.purgeSettledBefore(cutoff, limit)).removed();
        if (gone > 0) {
            log.info("Purged {} settled Strava event receipts", gone);
        }
        // And the PENDING rows nobody can ever work: their athlete has no connection any more.
        int orphaned = SlicedPurge.run(queue::purgeOrphanedPending).removed();
        if (orphaned > 0) {
            log.info("Purged {} pending Strava event receipts of athletes with no connection", orphaned);
        }
    }
}
