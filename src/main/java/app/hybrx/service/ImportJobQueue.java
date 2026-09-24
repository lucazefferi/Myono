package app.hybrx.service;

import app.hybrx.model.ImportJob;
import app.hybrx.repository.ImportJobRepository;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The transactional half of the FIT import queue: claiming jobs and recording their outcome.
 *
 * <p>Every RUNNING attempt has a claim token. Worker transitions lock the row and verify that token
 * before changing it, so a stale worker can never overwrite a newer attempt.
 */
@Component
public class ImportJobQueue {

    private static final Logger log = LoggerFactory.getLogger(ImportJobQueue.class);

    /** Immutable capability handed to one worker for one concrete attempt. */
    public record ClaimedJob(UUID jobId, UUID token) {
        public ClaimedJob {
            if (jobId == null || token == null) {
                throw new IllegalArgumentException("FIT claim requires job id and token");
            }
        }
    }

    private final ImportJobRepository jobs;

    public ImportJobQueue(ImportJobRepository jobs) {
        this.jobs = jobs;
    }

    /** Claims up to {@code batchSize} queued jobs and assigns each a fresh fencing token. */
    @Transactional
    public List<ClaimedJob> claim(int batchSize) {
        List<ImportJob> claimed = jobs.claimPending(
                ImportJob.Status.PENDING, PageRequest.of(0, batchSize));
        return claimed.stream().map(job -> {
            UUID token = UUID.randomUUID();
            job.markRunning(token);
            return new ClaimedJob(job.getId(), token);
        }).toList();
    }

    @Transactional(readOnly = true)
    public Optional<ImportJob> find(UUID jobId) {
        return jobs.findById(jobId);
    }

    /**
     * Applies a state transition only if this worker still owns the RUNNING attempt.
     *
     * <p>The row lock makes token-check + mutation one atomic operation. Returning {@code false}
     * means the claim became stale (for example after watchdog recovery), so the caller must not
     * pretend it completed the newer attempt.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean transition(ClaimedJob claim, Consumer<ImportJob> change) {
        Optional<ImportJob> found = jobs.findForUpdateById(claim.jobId());
        if (found.isEmpty()) {
            log.warn("FIT job {} disappeared before its status could be recorded", claim.jobId());
            return false;
        }

        ImportJob job = found.get();
        if (!job.isOwnedBy(claim.token())) {
            log.warn("Ignoring stale FIT worker transition for job {}", claim.jobId());
            return false;
        }

        change.accept(job);
        return true;
    }

    /**
     * Closes as failed the RUNNING jobs that are old and are not actually executing in this JVM.
     *
     * <p>It was called {@code requeueStuck} and took the maximum number of attempts, from the days
     * it put the job back in the queue; since the audit's C-2 it closes it, and the number decided
     * nothing (scan round 3). The active-id exclusion is intentionally process-local because production currently has
     * one replica. After a crash/restart the set is empty, so abandoned rows are recoverable. A live
     * long-running import is left alone no matter how old its {@code started_at} becomes.
     *
     * @return the jobs it closed, whose files the caller forgets once this has committed
     */
    @Transactional
    public List<ImportJob> failAbandoned(Duration stuckAfter, Set<UUID> activeJobIds) {
        List<ImportJob> stuck = jobs.findStuckForUpdate(
                ImportJob.Status.RUNNING, Instant.now().minus(stuckAfter));
        List<ImportJob> closed = new java.util.ArrayList<>();
        for (ImportJob job : stuck) {
            if (activeJobIds.contains(job.getId())) {
                continue;
            }
            // Failed, not retried - whatever the attempt count. A RUNNING row this process is not
            // executing means the process that was executing it is gone, and the file is the most
            // likely reason: the security audit of September 2026 (C-2) showed a large .fit ending
            // the JVM, this watchdog putting it back, and the next attempt ending the JVM again,
            // three times. A file that killed the process once is not worth a second try on the
            // same heap; the athlete is told, and can upload it again by hand if it was a restart
            // at the wrong moment - which costs one click, against a restart that signs everybody
            // out. The transient failures the poller retries itself are bounded there, by
            // app.import.max-attempts.
            job.markFailed("Import was interrupted. Upload the file again if it should be retried.");
            closed.add(job);
        }
        return closed;
    }
}
