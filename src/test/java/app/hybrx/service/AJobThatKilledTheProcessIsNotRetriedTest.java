package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.ImportJob;
import app.hybrx.repository.ImportJobRepository;

/**
 * Un job trovato RUNNING da un processo che non lo sta eseguendo viene fallito, non riprovato.
 *
 * <p>Audit di sicurezza di settembre 2026, C-2: un {@code .fit} grande terminava la JVM, il
 * watchdog rimetteva il job in coda dopo dieci minuti, e il tentativo successivo terminava la JVM
 * di nuovo — fino a tre volte, con tutti gli atleti disconnessi a ogni riavvio. Un file che ha
 * ucciso il processo una volta non merita un secondo tentativo sullo stesso heap; l'atleta lo
 * ricarica a mano se era un riavvio nel momento sbagliato.
 */
class AJobThatKilledTheProcessIsNotRetriedTest {

    @Test
    @DisplayName("un job RUNNING abbandonato viene fallito al primo recupero, anche al primo tentativo")
    void aStuckJobIsFailedNotRetried() {
        ImportJobRepository jobs = mock(ImportJobRepository.class);
        ImportJob job = new ImportJob(UUID.randomUUID(), UUID.randomUUID(), "long.fit",
                "/data/fit/x.fit", "sha");
        job.markRunning(UUID.randomUUID()); // primo tentativo, poi il processo e' morto
        when(jobs.findStuckForUpdate(any(), any())).thenReturn(List.of(job));

        List<ImportJob> recovered = new ImportJobQueue(jobs).failAbandoned(Duration.ofMinutes(10),
                Set.of());

        assertThat(recovered).containsExactly(job);
        assertThat(job.getStatus()).isEqualTo(ImportJob.Status.FAILED);
        assertThat(job.getErrorMessage()).contains("Upload the file again");
    }

    @Test
    @DisplayName("un job che questo processo sta ancora eseguendo non viene toccato")
    void aJobThisProcessIsRunningIsLeftAlone() {
        ImportJobRepository jobs = mock(ImportJobRepository.class);
        ImportJob job = new ImportJob(UUID.randomUUID(), UUID.randomUUID(), "long.fit",
                "/data/fit/x.fit", "sha");
        job.markRunning(UUID.randomUUID());
        when(jobs.findStuckForUpdate(any(), any())).thenReturn(List.of(job));

        List<ImportJob> recovered = new ImportJobQueue(jobs).failAbandoned(Duration.ofMinutes(10),
                Set.of(job.getId()));

        assertThat(recovered).isEmpty();
        assertThat(job.getStatus()).isEqualTo(ImportJob.Status.RUNNING);
    }
}
