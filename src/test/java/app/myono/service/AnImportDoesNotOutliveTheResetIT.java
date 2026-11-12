package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.model.ImportJob;
import app.myono.repository.ImportJobRepository;
import app.myono.service.fit.FitParser;

/**
 * Un {@code .FIT} a metà dell'importazione non sopravvive a «Ricomincia da zero» (taglio 9, D9, 27/09), su
 * PostgreSQL.
 *
 * <p><b>Prima.</b> L'importazione legge il file e scrive l'attività in una transazione sua, che non toccava
 * la riga del lavoro. Un reset che arrivava mentre un file era a metà cancellava {@code import_jobs} e
 * {@code activities} senza vedere l'attività non ancora chiusa: l'importazione chiudeva dopo, e
 * l'allenamento restava, con i suoi campioni, sotto «I tuoi dati sono stati azzerati».
 *
 * <p><b>Ora</b> l'importazione prende la riga del suo lavoro ({@code FOR SHARE}) per prima, e il reset
 * cancella {@code import_jobs} per secondo (dopo i consensi della salute, l'altro cancello): aspetta la fine
 * dell'importazione e porta via anche quello che ha scritto. <b>Con una seduta pianificata nel giorno del
 * file</b> (critica al piano, E6): l'importazione la chiude nella sua transazione, e con le sedute cancellate
 * prima dei lavori il reset l'avrebbe tenuta sotto lucchetto aspettando il lavoro - un deadlock, e un 500 su
 * «Ricomincia da zero».
 *
 * <p>Costruita per non bloccarsi: ogni attesa ha un tetto, e l'importazione chiude quando il reset aspetta
 * sul lucchetto ({@code pg_stat_activity}) o ha già finito.
 */
@SpringBootTest
@RequiresDocker
class AnImportDoesNotOutliveTheResetIT extends DatabaseIntegrationTestBase {

    private static final String PASSWORD = "Allenamento-di-prova-2";

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate transactions;
    @Autowired private FitImportService imports;
    @Autowired private FitFileStorage storage;
    @Autowired private FitParser parser;
    @Autowired private ImportJobRepository jobs;
    @Autowired private GdprService gdpr;
    @Autowired private PasswordEncoder passwords;

    @Test
    @DisplayName("il reset aspetta l'importazione in corso e si porta via anche il suo allenamento")
    void theResetWaitsAndTakesIt() throws Exception {
        UUID athlete = ItUsers.insert(jdbc, "import-reset");
        jdbc.update("UPDATE users SET password_hash = ?, time_zone = 'Europe/Rome' WHERE id = ?",
                passwords.encode(PASSWORD), athlete);
        byte[] fit = Files.readAllBytes(Path.of("src/test/resources/fixtures/running.fit"));
        UUID fileId = UUID.randomUUID();
        String stored = storage.store(athlete, fileId, fit);
        ImportJob job = jobs.saveAndFlush(
                new ImportJob(fileId, athlete, "corsa.fit", stored, storage.sha256(fit)));
        takenByTheTest(job);
        // La seduta del giorno del file, che l'importazione chiude nella sua transazione.
        var day = parser.parse(storage.resolve(stored)).startTime()
                .atZone(ZoneId.of("Europe/Rome")).toLocalDate();
        jdbc.update("INSERT INTO planned_sessions (id, user_id, sport_type, planned_on) VALUES (?, ?, 'RUNNING', ?)",
                UUID.randomUUID(), athlete, day);

        CountDownLatch imported = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            Future<?> importing = threads.submit(() -> transactions.executeWithoutResult(status -> {
                imports.importJob(job);
                imported.countDown();
                await(release);
            }));
            assertThat(imported.await(30, TimeUnit.SECONDS)).as("l'importazione ha scritto").isTrue();
            Future<Boolean> resetting = threads.submit(() -> gdpr.resetRecordedData(athlete, PASSWORD));
            long until = System.currentTimeMillis() + 20_000;
            while (!resetting.isDone() && !aTransactionWaitsOnALock() && System.currentTimeMillis() < until) {
                Thread.sleep(20);
            }
            release.countDown();
            importing.get(30, TimeUnit.SECONDS);
            assertThat(resetting.get(30, TimeUnit.SECONDS)).as("il reset riuscito, senza un deadlock").isTrue();
        } finally {
            release.countDown();
            threads.shutdownNow();
        }

        assertThat(jdbc.queryForObject("SELECT count(*) FROM activities WHERE user_id = ?",
                Integer.class, athlete)).as("nessun allenamento sopravvissuto al reset").isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM import_jobs WHERE user_id = ?",
                Integer.class, athlete)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM planned_sessions WHERE user_id = ?",
                Integer.class, athlete)).isZero();
    }

    @Test
    @DisplayName("un lavoro che il reset ha già tolto non si importa più")
    void aJobTheResetTookIsNotImported() throws Exception {
        UUID athlete = ItUsers.insert(jdbc, "import-dopo-reset");
        byte[] fit = Files.readAllBytes(Path.of("src/test/resources/fixtures/running.fit"));
        UUID fileId = UUID.randomUUID();
        String stored = storage.store(athlete, fileId, fit);
        ImportJob job = jobs.saveAndFlush(
                new ImportJob(fileId, athlete, "corsa.fit", stored, storage.sha256(fit)));
        jdbc.update("DELETE FROM import_jobs WHERE id = ?", job.getId());

        imports.importJob(job);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM activities WHERE user_id = ?",
                Integer.class, athlete)).as("il file letto dopo il reset non scrive niente").isZero();
    }

    /**
     * Il lavoro della prova lo importa la prova, e nessun poller deve vederlo {@code PENDING}. Non basta fermare
     * il poller di questo contesto: nella corsa intera delle IT i contesti di Spring delle prove di prima restano
     * vivi nella stessa JVM, con il loro poller ogni cinque secondi, e uno di loro prendeva il lavoro; le due
     * importazioni dello stesso file finivano in un deadlock e questa prova andava rossa (27/09, vista rossa
     * con la sola patch dei difetti del taglio 9). {@code RUNNING} da adesso: il poller non lo prende, e il
     * controllo dei lavori bloccati lo guarda solo dopo dieci minuti.
     */
    private void takenByTheTest(ImportJob job) {
        jdbc.update("UPDATE import_jobs SET status = 'RUNNING', started_at = now() WHERE id = ?", job.getId());
    }

    private boolean aTransactionWaitsOnALock() {
        Integer waiting = jdbc.queryForObject("""
                SELECT count(*) FROM pg_stat_activity
                WHERE wait_event_type = 'Lock' AND datname = current_database()
                """, Integer.class);
        return waiting != null && waiting > 0;
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(30, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
