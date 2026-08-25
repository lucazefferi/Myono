package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import app.koraei.model.ImportJob;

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
        UUID jobId = UUID.randomUUID();
        when(queue.claim(1)).thenReturn(List.of(jobId));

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
        UUID jobId = UUID.randomUUID();
        when(queue.claim(1)).thenReturn(List.of(jobId));
        doThrow(new TaskRejectedException("busy")).when(executor).execute(any(Runnable.class));

        ImportJobPoller poller = new ImportJobPoller(
                queue, mock(FitImportService.class), executor, mock(ImportMetrics.class), (short) 3);

        poller.pollQueue();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Consumer<ImportJob>> change = ArgumentCaptor.forClass(Consumer.class);
        verify(queue).transition(eq(jobId), change.capture());

        ImportJob job = new ImportJob(jobId, UUID.randomUUID(), "run.fit", "u/run.fit", "hash");
        job.markRunning();
        assertThat(job.getAttempts()).isEqualTo((short) 1);

        change.getValue().accept(job);

        assertThat(job.getStatus()).isEqualTo(ImportJob.Status.PENDING);
        assertThat(job.getStartedAt()).isNull();
        assertThat(job.getAttempts()).isZero();
    }
}
