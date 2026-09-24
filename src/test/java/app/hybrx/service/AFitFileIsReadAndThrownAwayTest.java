package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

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
        // The queue applies the change to the job it hands back, as the real one does under its lock.
        when(queue.transition(any(), any())).thenAnswer(call -> {
            @SuppressWarnings("unchecked")
            java.util.function.Consumer<ImportJob> change = call.getArgument(1);
            change.accept(job);
            return true;
        });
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

    /**
     * Scan S-138: senza volume, un file in coda sul contenitore che un deploy ha sostituito non c'è
     * su quello nuovo, e il lavoro finiva con «il file è danneggiato». Chi lo legge cerca il difetto
     * nel suo orologio; il file andava solo ricaricato.
     */
    @Test
    @DisplayName("un file sparito con un riavvio dice di ricaricarlo, non che è danneggiato")
    void aFileLostInARestartIsNotCalledDamaged() {
        when(importService.importJob(job)).thenThrow(new FitParsingException("Cannot read stored file",
                new java.nio.file.NoSuchFileException("athlete/corsa.fit")));

        runOnce();

        assertThat(job.getErrorMessage()).isEqualTo(app.hybrx.model.ImportJob.LOST);
    }

    /** Il parser vero, su un file che non c'è: la causa che il poller guarda è quella che arriva. */
    @Test
    @DisplayName("il parser vero, su un file che non c'è, dà la causa che il poller riconosce")
    void theRealParserSaysTheFileIsMissing(@org.junit.jupiter.api.io.TempDir java.nio.file.Path temp) {
        FitParsingException missing = org.assertj.core.api.Assertions.catchThrowableOfType(
                FitParsingException.class,
                () -> new app.hybrx.service.fit.GarminFitParser(500_000).parse(temp.resolve("corsa.fit")));

        assertThat(ImportJobPoller.whyItFailed(missing)).isEqualTo(app.hybrx.model.ImportJob.LOST);
    }

    @Test
    @DisplayName("un file che si legge ma non si decodifica resta un file danneggiato")
    void anUndecodableFileIsStillCalledDamaged() {
        when(importService.importJob(job)).thenThrow(new FitParsingException("rotto"));

        runOnce();

        assertThat(job.getErrorMessage()).contains("damaged");
    }

    @Test
    @DisplayName("un errore passeggero tiene il file, perché il prossimo tentativo lo rilegge")
    void aRetryKeepsTheFile() {
        when(importService.importJob(job)).thenThrow(new IllegalStateException("database lento"));

        runOnce();

        verify(importService, never()).forgetTheFile(any());
    }
}
