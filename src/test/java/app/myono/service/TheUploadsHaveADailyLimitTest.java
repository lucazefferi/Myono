package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.UploadResult;
import app.myono.dto.UploadedFile;
import app.myono.repository.ImportJobRepository;
import app.myono.util.IdGenerator;

/**
 * Un atleta carica al massimo {@link UploadService#FILES_PER_DAY} file al giorno.
 *
 * <p><b>Scan S-088.</b> Il limite della pagina era sulle richieste all'ora, e dieci richieste da venti
 * file bastavano a riempire il volume del database: il disco lo misura il numero di file, non quello
 * delle richieste. Contato nel database, quindi vale anche dopo un riavvio; il file oltre il limite
 * non viene nemmeno salvato.
 */
class TheUploadsHaveADailyLimitTest {

    private final UUID athlete = UUID.randomUUID();
    private final byte[] bytes = {1, 2, 3};
    private final ImportJobRepository jobs = mock(ImportJobRepository.class);
    private final FitFileValidator validator = mock(FitFileValidator.class);
    private final FitFileStorage storage = mock(FitFileStorage.class);
    private final UploadService service = new UploadService(jobs, validator, storage, new IdGenerator(),
            new org.springframework.transaction.support.TransactionTemplate(
                    mock(org.springframework.transaction.PlatformTransactionManager.class)),
            mock(DiskSpace.class));

    private UploadResult upload(long alreadyToday) {
        when(validator.validate("run.fit", bytes)).thenReturn(null);
        when(storage.sha256(bytes)).thenReturn("a".repeat(64));
        when(jobs.countByUserIdAndCreatedAtAfter(eq(athlete), any(Instant.class))).thenReturn(alreadyToday);
        when(storage.store(eq(athlete), any(), eq(bytes))).thenReturn("path.fit");
        when(jobs.insertPendingIfAbsent(any(), any(), any(), any(), any(), any(), any())).thenReturn(1);
        return service.queue(athlete, List.of(new UploadedFile("run.fit", bytes))).getFirst();
    }

    @Test
    @DisplayName("oltre il limite del giorno il file è rifiutato, e non viene salvato")
    void pastTheLimitNothingIsStored() {
        UploadResult result = upload(UploadService.FILES_PER_DAY);

        assertThat(result.outcome()).isEqualTo(UploadResult.Outcome.REJECTED);
        assertThat(result.messageKey()).isEqualTo("import.upload.daily-limit");
        verify(storage, never()).store(any(), any(), any());
    }

    @Test
    @DisplayName("sotto il limite il file entra in coda come sempre")
    void underTheLimitTheFileIsQueued() {
        assertThat(upload(UploadService.FILES_PER_DAY - 1).outcome()).isEqualTo(UploadResult.Outcome.QUEUED);
    }
}
