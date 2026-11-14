package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.UploadResult;
import app.myono.dto.UploadedFile;
import app.myono.repository.ImportJobRepository;
import app.myono.util.IdGenerator;

/** Filesystem writes are compensated when the authoritative DB insert does not survive. */
class UploadServiceAtomicityTest {

    @Test
    void batchEntryPointDoesNotOwnOneDatabaseTransaction() throws Exception {
        assertThat(UploadService.class.getMethod("queue", UUID.class, List.class)
                .isAnnotationPresent(Transactional.class))
                .as("each file needs an independent DB transaction because filesystem writes cannot roll back")
                .isFalse();
    }

    @Test
    void concurrentDuplicateDeletesOnlyItsOwnStoredCopy() {
        Fixture fixture = new Fixture();
        when(fixture.jobs.insertPendingIfAbsent(
                eq(fixture.jobId), eq(fixture.userId), eq("run.fit"), eq(fixture.path),
                eq(fixture.hash), any(Instant.class), isNull()))
                .thenReturn(0);

        UploadResult result = fixture.service.queue(
                fixture.userId, List.of(new UploadedFile("run.fit", fixture.bytes)))
                .getFirst();

        assertThat(result.outcome()).isEqualTo(UploadResult.Outcome.DUPLICATE);
        verify(fixture.storage).delete(fixture.path);
    }

    @Test
    void databaseFailureRemovesTheUnreferencedFileAndPropagates() {
        Fixture fixture = new Fixture();
        IllegalStateException failure = new IllegalStateException("database unavailable");
        when(fixture.jobs.insertPendingIfAbsent(
                eq(fixture.jobId), eq(fixture.userId), eq("run.fit"), eq(fixture.path),
                eq(fixture.hash), any(Instant.class), isNull()))
                .thenThrow(failure);

        assertThatThrownBy(() -> fixture.service.queue(
                fixture.userId, List.of(new UploadedFile("run.fit", fixture.bytes))))
                .isSameAs(failure);

        verify(fixture.storage).delete(fixture.path);
    }

    private static final class Fixture {
        final UUID userId = UUID.randomUUID();
        final UUID jobId = UUID.randomUUID();
        final byte[] bytes = {1, 2, 3};
        final String hash = "a".repeat(64);
        final String path = userId + "/" + jobId + ".fit";
        final ImportJobRepository jobs = mock(ImportJobRepository.class);
        final FitFileValidator validator = mock(FitFileValidator.class);
        final FitFileStorage storage = mock(FitFileStorage.class);
        final IdGenerator ids = mock(IdGenerator.class);
        final UploadService service = new UploadService(jobs, validator, storage, ids,
                new org.springframework.transaction.support.TransactionTemplate(
                        mock(org.springframework.transaction.PlatformTransactionManager.class)),
                mock(DiskSpace.class));

        Fixture() {
            when(validator.validate("run.fit", bytes)).thenReturn(null);
            when(storage.sha256(bytes)).thenReturn(hash);
            when(jobs.existsByUserIdAndFileSha256(userId, hash)).thenReturn(false);
            when(ids.newId()).thenReturn(jobId);
            when(storage.store(userId, jobId, bytes)).thenReturn(path);
        }
    }
}
