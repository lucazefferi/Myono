package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import app.myono.controller.ImportController;
import app.myono.dto.UploadResult;
import app.myono.dto.UploadedFile;
import app.myono.model.ImportJob;
import app.myono.repository.ImportJobRepository;
import app.myono.util.IdGenerator;

/**
 * La coda dei {@code .FIT} tiene al più {@link UploadService#MOST_PENDING} file in attesa per atleta, i conti si fanno
 * sotto il lucchetto dell'atleta, e il conto del giorno viene prima di dimenticare un tentativo fallito (14/11). La
 * corsa vera fra due richieste la prova {@code AnAthletesUploadsAreCountedUnderALockIT}.
 */
class TheUploadQueueHasAPlacePerAthleteTest {

    private final UUID athlete = UUID.randomUUID();
    private final byte[] bytes = {1, 2, 3};
    private final ImportJobRepository jobs = mock(ImportJobRepository.class);
    private final FitFileValidator validator = mock(FitFileValidator.class);
    private final FitFileStorage storage = mock(FitFileStorage.class);
    private final DiskSpace disk = mock(DiskSpace.class);
    private final UploadService service = new UploadService(jobs, validator, storage, new IdGenerator(),
            new TransactionTemplate(mock(PlatformTransactionManager.class)), disk);

    private UploadResult upload(long waiting) {
        when(validator.validate("run.fit", bytes)).thenReturn(null);
        when(storage.sha256(bytes)).thenReturn("a".repeat(64));
        when(jobs.countByUserIdAndStatus(athlete, ImportJob.Status.PENDING)).thenReturn(waiting);
        when(storage.store(eq(athlete), any(), eq(bytes))).thenReturn("path.fit");
        when(jobs.insertPendingIfAbsent(any(), any(), any(), any(), any(), any(), any())).thenReturn(1);
        return service.queue(athlete, List.of(new UploadedFile("run.fit", bytes))).getFirst();
    }

    @Test
    @DisplayName("la coda di un atleta sono due richieste piene, né una di più né una di meno")
    void theQueueIsTwoFullRequests() {
        assertThat(UploadService.MOST_PENDING).isEqualTo(2 * ImportController.MAX_FILES_PER_REQUEST);
    }

    @Test
    @DisplayName("con la coda dell'atleta piena il file è rifiutato, e non si salva")
    void aFullQueueRefuses() {
        UploadResult result = upload(UploadService.MOST_PENDING);

        assertThat(result.outcome()).isEqualTo(UploadResult.Outcome.REJECTED);
        assertThat(result.messageKey()).isEqualTo("import.upload.queue-full");
        verify(storage, never()).store(any(), any(), any());
    }

    @Test
    @DisplayName("con un posto libero il file entra in coda")
    void aPlaceLeftQueues() {
        assertThat(upload(UploadService.MOST_PENDING - 1).outcome()).isEqualTo(UploadResult.Outcome.QUEUED);
    }

    @Test
    @DisplayName("prima il lucchetto, poi il conto del giorno, poi il tentativo fallito dimenticato")
    void theLockThenTheCountThenTheForgetting() {
        upload(0);

        InOrder order = inOrder(jobs);
        order.verify(jobs).lockUploadsOf(anyString());
        order.verify(jobs).countByUserIdAndCreatedAtAfter(eq(athlete), any(Instant.class));
        order.verify(jobs).forgetWhatKeptNothing(athlete, "a".repeat(64));
        order.verify(jobs).insertPendingIfAbsent(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("al tetto del giorno un tentativo fallito non si dimentica: resta, e continua a contare")
    void atTheLimitNothingIsForgotten() {
        when(jobs.countByUserIdAndCreatedAtAfter(eq(athlete), any(Instant.class))).thenReturn((long) UploadService.FILES_PER_DAY);

        assertThat(upload(0).messageKey()).isEqualTo("import.upload.daily-limit");
        verify(jobs, never()).forgetWhatKeptNothing(any(), any());
    }

    @Test
    @DisplayName("con il disco quasi pieno il file non si legge, non si conta e non si salva")
    void aFullDiskRefusesFirst() {
        when(validator.validate("run.fit", bytes)).thenReturn(null);
        when(disk.almostFull()).thenReturn(true);

        UploadResult result = service.queue(athlete, List.of(new UploadedFile("run.fit", bytes))).getFirst();

        assertThat(result.messageKey()).isEqualTo(DiskSpace.FULL);
        verifyNoInteractions(jobs);
        verify(storage, never()).store(any(), any(), any());
    }
}
