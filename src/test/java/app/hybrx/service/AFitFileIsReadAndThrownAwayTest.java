package app.hybrx.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import app.hybrx.exception.FitParsingException;
import app.hybrx.model.ImportJob;
import app.hybrx.service.ImportJobQueue.ClaimedJob;

/**
 * Un {@code .FIT} si legge e si butta, quando il suo lavoro è finito e non prima.
 *
 * <p>Deciso il 23/09: <i>«una volta che l'abbiamo letto perché non scartare?»</i>. Il file porta la
 * traccia GPS e dopo l'import nessuno lo rilegge. Ma un lavoro che riprova ne ha ancora bisogno: si
 * butta sullo stato finale, completato o fallito, mai su un nuovo tentativo.
 */
class AFitFileIsReadAndThrownAwayTest {

    private final UUID token = UUID.randomUUID();
    private final ImportJob job = new ImportJob(UUID.randomUUID(), UUID.randomUUID(), "corsa.fit",
            "athlete/corsa.fit", "abc");
    private final ImportJobQueue queue = mock(ImportJobQueue.class);
    private final FitImportService importService = mock(FitImportService.class);

    private void runOnce() {
        job.markRunning(token);
        ThreadPoolTaskExecutor executor = mock(ThreadPoolTaskExecutor.class);
        when(executor.getMaxPoolSize()).thenReturn(1);
        doAnswer(call -> {
            ((Runnable) call.getArgument(0)).run();
            return null;
        }).when(executor).execute(any(Runnable.class));
        when(queue.claim(anyInt())).thenReturn(List.of(new ClaimedJob(job.getId(), token)));
        when(queue.find(job.getId())).thenReturn(Optional.of(job));
        when(queue.transition(any(), any())).thenReturn(true);
        new ImportJobPoller(queue, importService, executor, mock(ImportMetrics.class), (short) 3)
                .pollQueue();
    }

    @Test
    @DisplayName("un import riuscito butta il file")
    void aCompletedImportThrowsTheFileAway() {
        when(importService.importJob(job)).thenReturn(UUID.randomUUID());

        runOnce();

        verify(importService).forgetTheFile(job);
    }

    @Test
    @DisplayName("un file illeggibile si butta anche lui: non c'è niente da riprovare")
    void anUnreadableFileIsThrownAwayToo() {
        when(importService.importJob(job)).thenThrow(new FitParsingException("rotto"));

        runOnce();

        verify(importService).forgetTheFile(job);
    }

    @Test
    @DisplayName("un errore passeggero tiene il file, perché il prossimo tentativo lo rilegge")
    void aRetryKeepsTheFile() {
        when(importService.importJob(job)).thenThrow(new IllegalStateException("database lento"));

        runOnce();

        verify(importService, never()).forgetTheFile(any());
    }
}
