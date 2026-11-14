package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.dto.UploadResult;
import app.myono.dto.UploadedFile;

/**
 * I conti dei {@code .FIT} di un atleta reggono a più richieste insieme, e un tentativo fallito ricaricato conta
 * (14/11), su un PostgreSQL vero come {@code ImportPipelineIT}.
 *
 * <p>Nessun {@code DELETE FROM users}: ogni prova ha il suo atleta. E alla fine si aspetta la coda vuota, perché un
 * lavoro lasciato {@code PENDING} lo importerebbe in sottofondo un poller mentre un'altra classe cancella gli utenti
 * ({@code src/test/CLAUDE.md}).
 */
@SpringBootTest
@RequiresDocker
class AnAthletesUploadsAreCountedUnderALockIT extends DatabaseIntegrationTestBase {

    @Autowired private UploadService uploads;
    @Autowired private ImportJobPoller poller;
    @Autowired private FitFileStorage storage;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlatformTransactionManager transactions;

    @AfterEach
    void theQueueEmpties() {
        await().atMost(Duration.ofSeconds(60)).pollInterval(Duration.ofMillis(200)).untilAsserted(() -> {
            poller.pollQueue();
            assertThat(jdbc.queryForObject(
                    "SELECT count(*) FROM import_jobs WHERE status IN ('PENDING', 'RUNNING')", Integer.class))
                    .as("niente in coda e niente in corso").isZero();
        });
    }

    /** Un file che passa il controllo dell'intestazione, diverso per ogni {@code n}: la lettura lo rifiuterà. */
    private static byte[] fit(int n) {
        byte[] bytes = new byte[32];
        bytes[0] = 14;
        bytes[8] = '.';
        bytes[9] = 'F';
        bytes[10] = 'I';
        bytes[11] = 'T';
        bytes[20] = (byte) n;
        bytes[21] = (byte) (n >> 8);
        return bytes;
    }

    /** Lavori di oggi già letti, con un'impronta che nessun file ha. */
    private void alreadyToday(UUID athlete, int count, String status) {
        for (int i = 0; i < count; i++) {
            jdbc.update("""
                    INSERT INTO import_jobs (id, user_id, original_filename, stored_path, file_sha256, status, attempts,
                                             created_at)
                    VALUES (?, ?, 'old.fit', 'gone.fit', ?, ?, 1, now())
                    """, UUID.randomUUID(), athlete, String.format("%064x", i + 1L), status);
        }
    }

    @Test
    @DisplayName("otto file insieme con un posto solo nel giorno: ne entra uno, non otto")
    void eightAtOnceTakeOnePlace() throws Exception {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "caricamenti-insieme");
        alreadyToday(athlete, UploadService.FILES_PER_DAY - 1, "COMPLETED");
        int callers = 8;
        CountDownLatch ready = new CountDownLatch(callers);
        CountDownLatch start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(callers);
        try {
            List<Future<UploadResult>> futures = new ArrayList<>();
            for (int i = 0; i < callers; i++) {
                int n = i;
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    return uploads.queue(athlete, List.of(new UploadedFile("f" + n + ".fit", fit(n)))).getFirst();
                }));
            }
            ready.await();
            start.countDown();
            List<UploadResult> results = new ArrayList<>();
            for (Future<UploadResult> future : futures) {
                results.add(future.get());
            }

            assertThat(results).filteredOn(r -> r.outcome() == UploadResult.Outcome.QUEUED).hasSize(1);
            assertThat(results).filteredOn(r -> "import.upload.daily-limit".equals(r.messageKey()))
                    .hasSize(callers - 1);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM import_jobs WHERE user_id = ?", Integer.class,
                    athlete)).isEqualTo(UploadService.FILES_PER_DAY);
        } finally {
            start.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("al tetto del giorno un file fallito ricaricato conta: non si dimentica per fargli posto")
    void aFailedFileUploadedAgainCounts() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "caricamenti-falliti");
        alreadyToday(athlete, UploadService.FILES_PER_DAY - 1, "COMPLETED");
        byte[] failed = fit(9_999);
        jdbc.update("""
                INSERT INTO import_jobs (id, user_id, original_filename, stored_path, file_sha256, status, attempts,
                                         created_at)
                VALUES (?, ?, 'failed.fit', 'gone.fit', ?, 'FAILED', 3, now())
                """, UUID.randomUUID(), athlete, storage.sha256(failed));

        UploadResult again = uploads.queue(athlete, List.of(new UploadedFile("failed.fit", failed))).getFirst();

        assertThat(again.messageKey()).isEqualTo("import.upload.daily-limit");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM import_jobs WHERE user_id = ? AND status = 'FAILED'",
                Integer.class, athlete)).as("il tentativo fallito resta, e conta").isEqualTo(1);
    }

    /**
     * Dentro a una transazione che si annulla: i quaranta lavori {@code PENDING} non li vede nessun poller, e il
     * caricamento la condivide ({@code TransactionTemplate} si unisce a quella aperta).
     */
    @Test
    @DisplayName("con quaranta file in attesa il quarantunesimo aspetta, anche sotto il tetto del giorno")
    void fortyWaitingAreTheQueue() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "caricamenti-coda");
        TransactionTemplate outer = new TransactionTemplate(transactions);
        UploadResult result = outer.execute(status -> {
            status.setRollbackOnly();
            alreadyToday(athlete, UploadService.MOST_PENDING, "PENDING");
            return uploads.queue(athlete, List.of(new UploadedFile("one-more.fit", fit(1)))).getFirst();
        });

        assertThat(result.messageKey()).isEqualTo("import.upload.queue-full");
    }
}
