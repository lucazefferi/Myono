package app.koraei.service;



import app.koraei.model.ImportJob;
import app.koraei.repository.ImportJobRepository;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The transactional half of the import queue: claiming jobs and recording their outcome.
 *
 * <p>Separate from {@link ImportJobPoller} for a concrete reason, not tidiness. Spring applies
 * {@code @Transactional} through a proxy, so a method calling another method of the same object
 * bypasses it entirely — the annotation would silently do nothing. Putting these operations in
 * their own bean means every call arrives through the proxy and really runs in a transaction.
 */
@Component
public class ImportJobQueue {

    private static final Logger log = LoggerFactory.getLogger(ImportJobQueue.class);

    private final ImportJobRepository jobs;

    public ImportJobQueue(ImportJobRepository jobs) {
        this.jobs = jobs;
    }

    /**
     * Claims up to {@code batchSize} queued jobs and marks them {@code RUNNING}.
     *
     * <p>Short by design: the row locks taken by {@code FOR UPDATE SKIP LOCKED} last until this
     * transaction commits, and holding them across the seconds an import takes would make
     * concurrent workers queue up behind each other instead of working in parallel.
     *
     * @return the ids of the claimed jobs, safe to hand to worker threads
     */
    @Transactional
    public List<UUID> claim(int batchSize) {
        List<ImportJob> claimed = jobs.claimPending(ImportJob.Status.PENDING, PageRequest.of(0, batchSize));
        claimed.forEach(ImportJob::markRunning);
        return claimed.stream().map(ImportJob::getId).toList();
    }

    @Transactional(readOnly = true)
    public Optional<ImportJob> find(UUID jobId) {
        return jobs.findById(jobId);
    }

    /**
     * Applies a terminal state transition to a job.
     *
     * <p>{@code REQUIRES_NEW} is essential here: when an import fails, its transaction is already
     * marked for rollback, and reusing it would roll back the status update too — leaving the job
     * looking untouched and the athlete with no explanation.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void transition(UUID jobId, Consumer<ImportJob> change) {
        jobs.findById(jobId).ifPresentOrElse(
                job -> {
                    change.accept(job);
                    jobs.save(job);
                },
                () -> log.warn("Job {} disappeared before its status could be recorded", jobId));
    }

    /**
     * Returns jobs abandoned by a crashed process to the queue.
     *
     * @param stuckAfter how long a job may stay {@code RUNNING} before being considered abandoned
     * @param maxAttempts attempts after which a job is failed instead of retried
     * @return how many jobs were recovered
     */
    @Transactional
    public int requeueStuck(Duration stuckAfter, short maxAttempts) {
        List<ImportJob> stuck = jobs.findStuck(ImportJob.Status.RUNNING, Instant.now().minus(stuckAfter));
        stuck.forEach(job -> {
            if (job.getAttempts() >= maxAttempts) {
                job.markFailed("Import was interrupted too many times.");
            } else {
                job.markForRetry("Import was interrupted, retrying.");
            }
        });
        return stuck.size();
    }
}
