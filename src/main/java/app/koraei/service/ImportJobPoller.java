package app.koraei.service;

import app.koraei.config.ImportExecutorConfig;
import app.koraei.exception.FitParsingException;
import app.koraei.model.ImportJob;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

/**
 * Drives the import queue: claims pending jobs, hands them to workers, records the outcome.
 *
 * <p>Polling every few seconds instead of reacting to an event is a deliberate simplification. It
 * needs no broker and keeps no in-memory backlog, it survives restarts by construction, and at MVP
 * volumes the few seconds between upload and processing are invisible next to the parsing itself
 * (spec §8.2).
 *
 * <p>The database is the queue and the executor is only the set of workers. A row is claimed only
 * when one of those workers is actually free; it must never sit {@code RUNNING} merely because a
 * Java executor accepted it into an in-memory waiting list.
 */
@Component
public class ImportJobPoller {

    private static final Logger log = LoggerFactory.getLogger(ImportJobPoller.class);

    /** A job still RUNNING after this long means the process holding it died. */
    private static final Duration STUCK_AFTER = Duration.ofMinutes(10);

    private final ImportJobQueue queue;
    private final FitImportService importService;
    private final ThreadPoolTaskExecutor executor;
    private final ImportMetrics metrics;
    private final short maxAttempts;

    public ImportJobPoller(
            ImportJobQueue queue,
            FitImportService importService,
            @Qualifier(ImportExecutorConfig.FIT_EXECUTOR_BEAN) ThreadPoolTaskExecutor executor,
            ImportMetrics metrics,
            @Value("${app.import.max-attempts:3}") short maxAttempts) {
        this.queue = queue;
        this.importService = importService;
        this.executor = executor;
        this.metrics = metrics;
        this.maxAttempts = maxAttempts;
    }

    /** Claims no more rows than can start processing immediately. */
    @Scheduled(fixedDelayString = "${app.import.poll-interval-ms:5000}")
    public void pollQueue() {
        int freeWorkers = Math.max(0, executor.getMaxPoolSize() - executor.getActiveCount());
        if (freeWorkers == 0) {
            return;
        }

        List<UUID> claimed = queue.claim(freeWorkers);
        for (UUID jobId : claimed) {
            try {
                executor.execute(() -> process(jobId));
            } catch (TaskRejectedException rejected) {
                // Capacity can only change in a tiny window between measuring and submitting. The
                // database row has already been claimed, so put it back immediately rather than
                // waiting ten minutes for the watchdog. This was not an import attempt and must not
                // consume one of the file's retry attempts.
                log.warn("FIT worker rejected claimed job {}; returning it to PENDING", jobId);
                queue.transition(jobId, ImportJob::releaseUnstartedClaim);
            }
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
     * permanently. It is crash recovery now, not normal back-pressure: jobs waiting for capacity
     * remain PENDING and are never visible here.
     */
    @Scheduled(fixedDelayString = "${app.import.watchdog-interval-ms:120000}")
    public void requeueStuckJobs() {
        int recovered = queue.requeueStuck(STUCK_AFTER, maxAttempts);
        if (recovered > 0) {
            log.warn("Re-queued {} job(s) stuck in RUNNING", recovered);
        }
    }
}
