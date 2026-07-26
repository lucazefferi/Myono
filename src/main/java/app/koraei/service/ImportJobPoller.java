package app.koraei.service;



import app.koraei.config.ImportExecutorConfig;
import app.koraei.exception.FitParsingException;
import app.koraei.model.ImportJob;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;


/**
 * Drives the import queue: claims pending jobs, hands them to workers, records the outcome.
 *
 * <p>Polling every few seconds instead of reacting to an event is a deliberate simplification. It
 * needs no broker and keeps no in-memory state, it survives restarts by construction, and at MVP
 * volumes the few seconds between upload and processing are invisible next to the parsing itself
 * (spec §8.2).
 */
@Component
public class ImportJobPoller {

    private static final Logger log = LoggerFactory.getLogger(ImportJobPoller.class);

    /** Jobs claimed per tick; matches the worker pool so none sit idle and none pile up. */
    private static final int CLAIM_BATCH = 4;

    /** A job still RUNNING after this long means the process holding it died. */
    private static final Duration STUCK_AFTER = Duration.ofMinutes(10);

    private final ImportJobQueue queue;
    private final FitImportService importService;
    private final Executor executor;
    private final ImportMetrics metrics;
    private final short maxAttempts;

    public ImportJobPoller(
            ImportJobQueue queue,
            FitImportService importService,
            @Qualifier(ImportExecutorConfig.EXECUTOR_BEAN) Executor executor,
            ImportMetrics metrics,
            @Value("${app.import.max-attempts:3}") short maxAttempts) {
        this.queue = queue;
        this.importService = importService;
        this.executor = executor;
        this.metrics = metrics;
        this.maxAttempts = maxAttempts;
    }

    /** Claims queued jobs and dispatches each to a worker thread. */
    @Scheduled(fixedDelayString = "${app.import.poll-interval-ms:5000}")
    public void pollQueue() {
        List<UUID> claimed = queue.claim(CLAIM_BATCH);
        for (UUID jobId : claimed) {
            executor.execute(() -> process(jobId));
        }
    }

    /**
     * Processes one claimed job through to a terminal state.
     *
     * <p>Nothing is allowed to escape this method. A job left in {@code RUNNING} by an uncaught
     * exception would show the athlete a spinner that never resolves, until the watchdog eventually
     * notices — so every path ends by recording either success, a retry, or a failure.
     */
    private void process(UUID jobId) {
        ImportJob job = queue.find(jobId).orElse(null);
        if (job == null) {
            log.warn("Claimed job {} vanished before processing", jobId);
            return;
        }

        long startedAt = System.nanoTime();
        try {
            UUID activityId = importService.importJob(job);
            queue.transition(jobId, j -> j.markCompleted(activityId));
            metrics.recordJob(elapsedSince(startedAt), "COMPLETED");

        } catch (FitParsingException e) {
            // The file itself is the problem, so retrying cannot help.
            log.info("Job {} rejected: {}", jobId, e.getMessage());
            queue.transition(jobId, j -> j.markFailed("The file is damaged or not a recognised activity file."));
            metrics.recordJob(elapsedSince(startedAt), "FAILED");

        } catch (RuntimeException e) {
            handleTransientFailure(job, e);
            metrics.recordJob(elapsedSince(startedAt), "RETRY");
        }
    }

    private java.time.Duration elapsedSince(long startNanos) {
        return java.time.Duration.ofNanos(System.nanoTime() - startNanos);
    }

    /**
     * Something other than the file failed — a brief database outage, a full disk. Those recover,
     * so the job returns to the queue until its attempt budget runs out.
     */
    private void handleTransientFailure(ImportJob job, RuntimeException e) {
        if (job.getAttempts() >= maxAttempts) {
            log.error("Job {} failed permanently after {} attempts", job.getId(), job.getAttempts(), e);
            queue.transition(job.getId(), j -> j.markFailed("Import failed. Please try uploading the file again."));
        } else {
            log.warn("Job {} failed on attempt {}, will retry", job.getId(), job.getAttempts(), e);
            queue.transition(job.getId(), j -> j.markForRetry("Temporary problem, retrying."));
        }
    }

    /**
     * Recovers jobs abandoned by a crashed process (spec §8.2).
     *
     * <p>Without this, a restart in the middle of an import would strand a row in {@code RUNNING}
     * permanently.
     */
    @Scheduled(fixedDelayString = "${app.import.watchdog-interval-ms:120000}")
    public void requeueStuckJobs() {
        int recovered = queue.requeueStuck(STUCK_AFTER, maxAttempts);
        if (recovered > 0) {
            log.warn("Re-queued {} job(s) stuck in RUNNING", recovered);
        }
    }
}
