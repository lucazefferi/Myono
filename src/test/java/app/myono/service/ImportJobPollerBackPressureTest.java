package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import app.myono.model.ImportJob;
import app.myono.service.ImportJobQueue.ClaimedJob;

/** Pins the rule that the database, not the Java executor, is the FIT backlog. */
class ImportJobPollerBackPressureTest {

    @Test
    void doesNotClaimAnythingWhenEveryWorkerIsBusy() {
        ImportJobQueue queue = mock(ImportJobQueue.class);
        ThreadPoolTaskExecutor executor = mock(ThreadPoolTaskExecutor.class);
        when(executor.getMaxPoolSize()).thenReturn(2);
        when(executor.getActiveCount()).thenReturn(2);

        ImportJobPoller poller = new ImportJobPoller(
                queue, mock(FitImportService.class), executor, mock(ImportMetrics.class), (short) 3);

        poller.pollQueue();

        verify(queue, never()).claim(anyInt());
    }

    @Test
    void claimsOnlyTheNumberOfWorkersThatCanStartNow() {
        ImportJobQueue queue = mock(ImportJobQueue.class);
        ThreadPoolTaskExecutor executor = mock(ThreadPoolTaskExecutor.class);
        when(executor.getMaxPoolSize()).thenReturn(2);
        when(executor.getActiveCount()).thenReturn(1);
        ClaimedJob claim = new ClaimedJob(UUID.randomUUID(), UUID.randomUUID());
        when(queue.claim(1)).thenReturn(List.of(claim));

        ImportJobPoller poller = new ImportJobPoller(
                queue, mock(FitImportService.class), executor, mock(ImportMetrics.class), (short) 3);

        poller.pollQueue();

        verify(queue).claim(1);
        verify(executor).execute(any(Runnable.class));
    }

    @Test
    void anExecutorRejectionReturnsTheClaimWithoutSpendingAnAttempt() {
        ImportJobQueue queue = mock(ImportJobQueue.class);
        ThreadPoolTaskExecutor executor = mock(ThreadPoolTaskExecutor.class);
        when(executor.getMaxPoolSize()).thenReturn(2);
        when(executor.getActiveCount()).thenReturn(1);
        ClaimedJob claim = new ClaimedJob(UUID.randomUUID(), UUID.randomUUID());
        when(queue.claim(1)).thenReturn(List.of(claim));
        doThrow(new TaskRejectedException("busy")).when(executor).execute(any(Runnable.class));

        ImportJobPoller poller = new ImportJobPoller(
                queue, mock(FitImportService.class), executor, mock(ImportMetrics.class), (short) 3);

        poller.pollQueue();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Consumer<ImportJob>> change = ArgumentCaptor.forClass(Consumer.class);
        verify(queue).transition(eq(claim), change.capture());

        ImportJob job = new ImportJob(claim.jobId(), UUID.randomUUID(), "run.fit", "u/run.fit", "hash");
        job.markRunning(claim.token());
        assertThat(job.getAttempts()).isEqualTo((short) 1);

        change.getValue().accept(job);

        assertThat(job.getStatus()).isEqualTo(ImportJob.Status.PENDING);
        assertThat(job.getStartedAt()).isNull();
        assertThat(org.springframework.test.util.ReflectionTestUtils.getField(job, "claimToken")).isNull();
        assertThat(job.getAttempts()).isZero();
    }

    @Test
    void watchdogReceivesTheIdsStillOwnedByThisJvm() {
        ImportJobQueue queue = mock(ImportJobQueue.class);
        ThreadPoolTaskExecutor executor = mock(ThreadPoolTaskExecutor.class);
        when(executor.getMaxPoolSize()).thenReturn(2);
        when(executor.getActiveCount()).thenReturn(1);
        ClaimedJob claim = new ClaimedJob(UUID.randomUUID(), UUID.randomUUID());
        when(queue.claim(1)).thenReturn(List.of(claim));

        // Mockito's executor does not run the Runnable, so the claim remains in the poller's
        // active set exactly like a long-running worker would.
        ImportJobPoller poller = new ImportJobPoller(
                queue, mock(FitImportService.class), executor, mock(ImportMetrics.class), (short) 3);
        poller.pollQueue();
        poller.failAbandonedJobs();

        verify(queue).failAbandoned(eq(Duration.ofMinutes(10)), eq(Set.of(claim.jobId())));
    }

    /**
     * Un lavoro chiuso dal watchdog è finito come uno chiuso dal poller, e il suo {@code .FIT} va via
     * allo stesso modo: la regola in radice dice «deleted when the job ends», e la strada del
     * watchdog non lo cancellava (scan, giro 3, S-178). Con un volume, la traccia GPS restava.
     */
    @Test
    void aJobTheWatchdogClosesLeavesNoFile() {
        ImportJobQueue queue = mock(ImportJobQueue.class);
        FitImportService imports = mock(FitImportService.class);
        ImportJob abandoned = new ImportJob(UUID.randomUUID(), UUID.randomUUID(), "long.fit",
                "/data/fit/x.fit", "sha");
        when(queue.failAbandoned(any(), any())).thenReturn(List.of(abandoned));
        ImportJobPoller poller = new ImportJobPoller(
                queue, imports, mock(ThreadPoolTaskExecutor.class), mock(ImportMetrics.class), (short) 3);

        poller.failAbandonedJobs();

        verify(imports).forgetTheFile(abandoned);
    }
}
