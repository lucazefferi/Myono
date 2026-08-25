package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import app.koraei.model.ImportJob;
import app.koraei.repository.ImportJobRepository;
import app.koraei.service.ImportJobQueue.ClaimedJob;

/** A worker may mutate only the exact RUNNING attempt it was given. */
class ImportJobClaimFencingTest {

    @Test
    void staleWorkerCannotCompleteANewerClaim() {
        UUID jobId = UUID.randomUUID();
        UUID oldToken = UUID.randomUUID();
        UUID newToken = UUID.randomUUID();
        ImportJob job = new ImportJob(jobId, UUID.randomUUID(), "run.fit", "u/run.fit", "hash");
        job.markRunning(oldToken);
        job.markForRetry("recovered");
        job.markRunning(newToken);

        ImportJobRepository repository = mock(ImportJobRepository.class);
        when(repository.findForUpdateById(jobId)).thenReturn(Optional.of(job));
        ImportJobQueue queue = new ImportJobQueue(repository);

        boolean changed = queue.transition(
                new ClaimedJob(jobId, oldToken),
                current -> current.markCompleted(UUID.randomUUID()));

        assertThat(changed).isFalse();
        assertThat(job.getStatus()).isEqualTo(ImportJob.Status.RUNNING);
        assertThat(job.getClaimToken()).isEqualTo(newToken);
    }

    @Test
    void currentWorkerCanCompleteItsOwnClaim() {
        UUID jobId = UUID.randomUUID();
        UUID token = UUID.randomUUID();
        UUID activityId = UUID.randomUUID();
        ImportJob job = new ImportJob(jobId, UUID.randomUUID(), "run.fit", "u/run.fit", "hash");
        job.markRunning(token);

        ImportJobRepository repository = mock(ImportJobRepository.class);
        when(repository.findForUpdateById(jobId)).thenReturn(Optional.of(job));
        ImportJobQueue queue = new ImportJobQueue(repository);

        boolean changed = queue.transition(
                new ClaimedJob(jobId, token),
                current -> current.markCompleted(activityId));

        assertThat(changed).isTrue();
        assertThat(job.getStatus()).isEqualTo(ImportJob.Status.COMPLETED);
        assertThat(job.getActivityId()).isEqualTo(activityId);
        assertThat(job.getClaimToken()).isNull();
    }
}
