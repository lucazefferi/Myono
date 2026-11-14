package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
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
import app.myono.repository.HealthConsentRepository;
import app.myono.repository.ImportJobRepository;

/**
 * «Elimina l'account» mentre un {@code .FIT} si importa, o mentre il telefono carica, non va in deadlock (verifiche
 * del taglio 9, 27/09), su PostgreSQL.
 *
 * <p><b>Prima.</b> La cancellazione cominciava da {@code DELETE FROM users}: prendeva la riga dell'atleta, e la
 * cascata aspettava la riga che il lavoro in corso tiene dal suo primo passo - il lavoro dell'importazione
 * ({@code FOR SHARE}, {@link ImportJobRepository#holdForImport}) o il consenso del caricamento
 * ({@link HealthConsentRepository#readUnderConsent}). Il lavoro, alla sua prima riga figlia di {@code users},
 * aspettava la riga dell'atleta: «deadlock detected». Tre volte su cinque PostgreSQL uccideva la cancellazione, e
 * l'atleta leggeva «Qualcosa è andato storto» con l'account ancora lì, dopo che la fonte esterna era stata scollegata e i
 * file cancellati dal disco.
 *
 * <p><b>Ora</b> la cancellazione toglie i due cancelli per primi, come il reset: aspetta il lavoro, che scrive e
 * chiude, e poi porta via l'account con quello che il lavoro ha scritto. I file e la fonte esterna dopo il commit.
 *
 * <p>Costruita per non bloccarsi: ogni attesa ha un tetto, e il lavoro scrive quando la cancellazione aspetta sul
 * lucchetto ({@code pg_stat_activity}) o ha già finito. Il lavoro dell'importazione nasce {@code RUNNING}: un
 * poller di un altro contesto di Spring rimasto vivo nella corsa intera non lo prende
 * ({@code AnImportDoesNotOutliveTheResetIT.takenByTheTest}).
 */
@SpringBootTest
@RequiresDocker
class AnAccountDeletionWaitsForTheWorkInFlightIT extends DatabaseIntegrationTestBase {

    private static final String PASSWORD = "Allenamento-di-prova-9";

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate transactions;
    @Autowired private GdprService gdpr;
    @Autowired private PasswordEncoder passwords;
    @Autowired private ImportJobRepository jobs;
    @Autowired private HealthConsentRepository consents;
    @Autowired private FitImportService imports;
    @Autowired private FitFileStorage storage;

    @Test
    @DisplayName("un .FIT a metà: la cancellazione lo aspetta, e se lo porta via con l'account")
    void theDeletionWaitsForTheImport() throws Exception {
        UUID athlete = anAthlete("elimina-durante-fit");
        byte[] fit = Files.readAllBytes(Path.of("src/test/resources/fixtures/running.fit"));
        UUID fileId = UUID.randomUUID();
        String stored = storage.store(athlete, fileId, fit);
        ImportJob job = jobs.saveAndFlush(new ImportJob(fileId, athlete, "corsa.fit", stored, storage.sha256(fit)));
        jdbc.update("UPDATE import_jobs SET status = 'RUNNING', started_at = now() WHERE id = ?", job.getId());

        // Il cancello preso, il file non ancora letto: la finestra in cui arrivava la cancellazione.
        race(athlete,
                () -> assertThat(jobs.holdForImport(job.getId(), athlete)).isEqualTo(1),
                () -> assertThat(imports.importJob(job)).as("l'importazione ha scritto").isNotNull());

        assertThat(Files.exists(storage.directoryFor(athlete)))
                .as("i file dal disco, dopo il commit").isFalse();
    }

    @Test
    @DisplayName("un caricamento dal telefono a metà: la cancellazione lo aspetta, e se lo porta via")
    void theDeletionWaitsForThePhone() throws Exception {
        UUID athlete = anAthlete("elimina-durante-telefono");
        jdbc.update("""
                INSERT INTO health_consents (user_id, scope, granted_at, text_version)
                VALUES (?, 'steps', now(), ?)""", athlete, HealthConsentRepository.TEXT_VERSION);

        race(athlete,
                () -> assertThat(consents.readUnderConsent(athlete, HealthConsentRepository.STEPS, Instant.now()))
                        .isTrue(),
                () -> jdbc.update("""
                        INSERT INTO health_daily_steps (user_id, provider, day, time_zone, steps, observed_at)
                        VALUES (?, 'HEALTH_CONNECT', ?, 'Europe/Rome', 6200, now())""",
                        athlete, LocalDate.now()));
    }

    private UUID anAthlete(String tag) {
        UUID athlete = ItUsers.insert(jdbc, tag);
        jdbc.update("UPDATE users SET password_hash = ?, time_zone = 'Europe/Rome' WHERE id = ?",
                passwords.encode(PASSWORD), athlete);
        return athlete;
    }

    /**
     * Il lavoro prende il suo cancello nella sua transazione; la cancellazione parte; quando aspetta su un
     * lucchetto (o ha finito), il lavoro scrive la sua riga figlia di {@code users} e chiude. Tutti e due devono
     * riuscire, e dell'atleta non deve restare niente.
     */
    private void race(UUID athlete, Runnable gate, Runnable write) throws Exception {
        CountDownLatch held = new CountDownLatch(1);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            Future<?> working = threads.submit(() -> transactions.executeWithoutResult(status -> {
                gate.run();
                held.countDown();
                await(go);
                write.run();
            }));
            assertThat(held.await(30, TimeUnit.SECONDS)).as("il lavoro ha preso il suo cancello").isTrue();
            Future<GdprService.Deletion> deleting = threads.submit(() -> gdpr.deleteAccount(athlete, PASSWORD));
            long until = System.currentTimeMillis() + 20_000;
            while (!deleting.isDone() && !aTransactionWaitsOnALock() && System.currentTimeMillis() < until) {
                Thread.sleep(20);
            }
            go.countDown();
            working.get(30, TimeUnit.SECONDS);
            assertThat(deleting.get(30, TimeUnit.SECONDS)).as("la cancellazione riuscita, senza un deadlock")
                    .isEqualTo(GdprService.Deletion.DELETED);
        } finally {
            go.countDown();
            threads.shutdownNow();
        }

        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE id = ?", Integer.class, athlete))
                .as("l'account non c'è più").isZero();
        assertThat(jdbc.queryForObject("""
                SELECT (SELECT count(*) FROM activities WHERE user_id = ?)
                     + (SELECT count(*) FROM health_daily_steps WHERE user_id = ?)
                     + (SELECT count(*) FROM import_jobs WHERE user_id = ?)
                     + (SELECT count(*) FROM health_consents WHERE user_id = ?)""",
                Integer.class, athlete, athlete, athlete, athlete))
                .as("e niente di quello che il lavoro ha scritto").isZero();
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
