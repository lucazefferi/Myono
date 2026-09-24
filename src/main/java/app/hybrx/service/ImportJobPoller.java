package app.hybrx.service;

import app.hybrx.config.ImportExecutorConfig;
import app.hybrx.exception.FitParsingException;
import app.hybrx.model.ImportJob;
import app.hybrx.service.ImportJobQueue.ClaimedJob;

import java.nio.file.NoSuchFileException;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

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
 * <p>The database is the durable queue. {@link #activeJobs} is deliberately not another queue: it
 * only records which claimed ids this single JVM is executing so the crash-recovery watchdog does
 * not mistake a legitimate long import for a dead process.
 */
@Component
public class ImportJobPoller {

    private static final Logger log = LoggerFactory.getLogger(ImportJobPoller.class);
    private static final Duration STUCK_AFTER = Duration.ofMinutes(10);

    private final ImportJobQueue queue;
    private final FitImportService importService;
    private final ThreadPoolTaskExecutor executor;
    private final ImportMetrics metrics;
    private final short maxAttempts;
    private final Set<UUID> activeJobs = ConcurrentHashMap.newKeySet();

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

        List<ClaimedJob> claimed = queue.claim(freeWorkers);
        for (ClaimedJob claim : claimed) {
            // Mark active before submission. Even the tiny gap between executor acceptance and the
            // worker starting must not look abandoned to the watchdog.
            activeJobs.add(claim.jobId());
            try {
                executor.execute(() -> process(claim));
            } catch (TaskRejectedException rejected) {
                activeJobs.remove(claim.jobId());
                log.warn("FIT worker rejected claimed job {}; returning it to PENDING", claim.jobId());
                queue.transition(claim, ImportJob::releaseUnstartedClaim);
            }
        }
    }

    /** Processes one claimed attempt through to a terminal or retry state. */
    private void process(ClaimedJob claim) {
        long startedAt = System.nanoTime();
        try {
            ImportJob job = queue.find(claim.jobId()).orElse(null);
            if (job == null) {
                log.warn("Claimed FIT job {} vanished before processing", claim.jobId());
                return;
            }
            if (!job.isOwnedBy(claim.token())) {
                log.warn("FIT job {} started with a stale claim; skipping it", claim.jobId());
                return;
            }

            try {
                UUID activityId = importService.importJob(job);
                if (queue.transition(claim, j -> j.markCompleted(activityId))) {
                    metrics.recordJob(elapsedSince(startedAt), "COMPLETED");
                    importService.forgetTheFile(job);
                }
            } catch (FitParsingException e) {
                log.info("Job {} rejected: {}", claim.jobId(), e.getMessage());
                if (queue.transition(claim, j -> j.markFailed(whyItFailed(e)))) {
                    metrics.recordJob(elapsedSince(startedAt), "FAILED");
                    importService.forgetTheFile(job);
                }
            } catch (RuntimeException e) {
                handleTransientFailure(claim, job, e);
                metrics.recordJob(elapsedSince(startedAt), "RETRY");
            }
        } finally {
            activeJobs.remove(claim.jobId());
        }
    }

    /**
     * What the athlete reads when a file is not imported.
     *
     * <p>A file that is not there is not a damaged file (scan S-138). There is no volume: a file
     * queued on the container a deploy replaced does not exist on the new one, and "damaged" sent the
     * athlete looking for a fault in their watch when the file only had to be uploaded again.
     */
    static String whyItFailed(FitParsingException e) {
        return e.getCause() instanceof NoSuchFileException
                ? "The file was lost when the service restarted, before it could be read. Upload it again."
                : "The file is damaged or not a recognised activity file.";
    }

    private Duration elapsedSince(long startNanos) {
        return Duration.ofNanos(System.nanoTime() - startNanos);
    }

    private void handleTransientFailure(ClaimedJob claim, ImportJob job, RuntimeException e) {
        if (job.getAttempts() >= maxAttempts) {
            log.error("Job {} failed permanently after {} attempts", job.getId(), job.getAttempts(), e);
            if (queue.transition(claim, j -> j.markFailed(
                    "Import failed. Please try uploading the file again."))) {
                importService.forgetTheFile(job);
            }
        } else {
            log.warn("Job {} failed on attempt {}, will retry", job.getId(), job.getAttempts(), e);
            queue.transition(claim, j -> j.markForRetry("Temporary problem, retrying."));
        }
    }

    /**
     * Closes as failed the jobs abandoned by a crashed process (see {@link ImportJobQueue#failAbandoned}).
     *
     * <p>Age alone is not proof of abandonment: a valid import may legitimately exceed ten minutes.
     * The watchdog therefore excludes ids that this JVM is still executing. After a process crash or
     * restart that set is empty and the durable RUNNING rows become recoverable.
     */
    @Scheduled(fixedDelayString = "${app.import.watchdog-interval-ms:120000}")
    public void failAbandonedJobs() {
        List<ImportJob> closed = queue.failAbandoned(STUCK_AFTER, Set.copyOf(activeJobs));
        // A job the watchdog closes has ended like any other, and its file goes the same way - after
        // the commit, as on the poller's own final states. It used to stay (scan, giro 3, S-178).
        closed.forEach(importService::forgetTheFile);
        if (!closed.isEmpty()) {
            log.warn("Closed {} abandoned FIT job(s) as failed", closed.size());
        }
    }
}
