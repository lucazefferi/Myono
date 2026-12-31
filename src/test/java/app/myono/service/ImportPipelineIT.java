package app.myono.service;

import app.myono.model.Accent;
import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.dto.ImportJobView;
import app.myono.dto.UploadResult;
import app.myono.dto.UploadedFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

/** End-to-end coverage of the FIT upload, durable queue, parser and telemetry store. */
@SpringBootTest
@RequiresDocker
class ImportPipelineIT extends DatabaseIntegrationTestBase {

    private static final Path FIXTURES = Path.of("src/test/resources/fixtures");

    @Autowired private UploadService uploadService;
    @Autowired private ImportJobPoller poller;
    @Autowired private ImportJobService importJobs;
    @Autowired private UserService users;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private FitFileStorage storage;

    private UUID athleteId;

    /**
     * La coda si svuota prima di cancellare gli utenti. Due prove finiscono con un file ancora in coda (il file rifiutato
     * caricato di nuovo, le copie simultanee), e un poller programmato - quello di questo contesto o di uno delle prove
     * di prima, vivi nella stessa JVM, ogni cinque secondi - lo importava in sottofondo mentre la prova dopo cancellava
     * tutti gli utenti: la CI del 05/10 si e' fermata qui, su «deadlock detected» in {@code DELETE FROM users}. Contati
     * sul banco, due prove su otto partivano con un lavoro {@code PENDING}. Si aspetta lo stato nel database, non un
     * poller: chiunque lo prenda, la coda e' vuota quando si cancella. E tutta la coda, non solo l'atleta di prima: un
     * lavoro lasciato da un'altra classe e' lo stesso lavoro in sottofondo.
     */
    @BeforeEach
    void createAthlete() {
        await().atMost(Duration.ofSeconds(60))
                .pollInterval(Duration.ofMillis(200))
                .untilAsserted(() -> {
                    poller.pollQueue();
                    assertThat(jdbc.queryForObject(
                            "SELECT count(*) FROM import_jobs WHERE status IN ('PENDING', 'RUNNING')", Integer.class))
                            .as("niente in coda e niente in corso").isZero();
                });
        jdbc.update("DELETE FROM users");
        athleteId = users.createAccount(
                "importer-" + UUID.randomUUID() + "@example.com",
                passwordEncoder.encode("correct horse battery staple"),
                "Test Athlete",
                Instant.now(),
                Accent.DEFAULT,
                LocalDate.of(1990, 4, 2)).id();
    }

    @Test
    @DisplayName("an uploaded file becomes an activity with all its telemetry")
    void importsActivityAndTelemetry() throws IOException {
        List<UploadResult> results = upload("running.fit");
        assertThat(results).singleElement()
                .satisfies(result -> assertThat(result.outcome()).isEqualTo(UploadResult.Outcome.QUEUED));

        runPipelineUntilSettled();

        Integer samples = jdbc.queryForObject(
                "SELECT count(*) FROM telemetry_samples WHERE user_id = ?", Integer.class, athleteId);
        assertThat(samples).isEqualTo(1800);
        assertThat(jdbc.queryForObject(
                "SELECT sport_type FROM activities WHERE user_id = ?", String.class, athleteId))
                .isEqualTo("RUNNING");
        assertThat(jdbc.queryForObject(
                "SELECT distance_m FROM activities WHERE user_id = ?", Double.class, athleteId))
                .isEqualTo(6000.0);
    }

    @Test
    @DisplayName("training load is computed and stored at import time")
    void computesTrainingLoad() throws IOException {
        upload("running.fit");
        runPipelineUntilSettled();
        Double load = jdbc.queryForObject(
                "SELECT training_load FROM activities WHERE user_id = ?", Double.class, athleteId);
        assertThat(load).isNotNull().isPositive();
    }

    @Test
    @DisplayName("uploading the same file twice imports it once")
    void isIdempotent() throws IOException {
        upload("running.fit");
        runPipelineUntilSettled();

        List<UploadResult> second = upload("running.fit");
        assertThat(second).singleElement()
                .satisfies(result -> assertThat(result.outcome()).isEqualTo(UploadResult.Outcome.DUPLICATE));

        Integer activities = jdbc.queryForObject(
                "SELECT count(*) FROM activities WHERE user_id = ?", Integer.class, athleteId);
        assertThat(activities).isEqualTo(1);
    }

    @Test
    @DisplayName("simultaneous copies of one FIT create one job and one stored file")
    void concurrentDuplicateUploadIsAtomic() throws Exception {
        byte[] bytes = Files.readAllBytes(FIXTURES.resolve("running.fit"));
        int callers = 8;
        CountDownLatch ready = new CountDownLatch(callers);
        CountDownLatch start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(callers);
        List<Future<UploadResult>> futures = new ArrayList<>();

        try {
            for (int i = 0; i < callers; i++) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    return uploadService.queue(
                            athleteId, List.of(new UploadedFile("running.fit", bytes))).getFirst();
                }));
            }
            ready.await();
            start.countDown();

            List<UploadResult> results = new ArrayList<>();
            for (Future<UploadResult> future : futures) {
                results.add(future.get());
            }

            assertThat(results).filteredOn(r -> r.outcome() == UploadResult.Outcome.QUEUED).hasSize(1);
            assertThat(results).filteredOn(r -> r.outcome() == UploadResult.Outcome.DUPLICATE).hasSize(callers - 1);
            assertThat(jdbc.queryForObject(
                    "SELECT count(*) FROM import_jobs WHERE user_id = ?", Integer.class, athleteId))
                    .isEqualTo(1);

            try (var files = Files.list(storage.directoryFor(athleteId))) {
                assertThat(files.filter(Files::isRegularFile).count()).isEqualTo(1);
            }
        } finally {
            start.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("a corrupt file fails its own job and leaves no partial data")
    void corruptFileFailsCleanly() throws IOException {
        upload("corrupt.fit");
        runPipelineUntilSettled();

        assertThat(importJobs.recentFor(athleteId)).singleElement()
                .satisfies(job -> {
                    assertThat(job.status()).isEqualTo("FAILED");
                    assertThat(job.errorMessage()).isNotNull().doesNotContain("Exception");
                });
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM activities WHERE user_id = ?", Integer.class, athleteId)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM telemetry_samples WHERE user_id = ?", Integer.class, athleteId)).isZero();
    }

    /**
     * Scan S-005: the key that stops a file being imported twice also stopped a file whose import had
     * failed - lost stored copy after a redeploy, reported as "damaged" - from ever being uploaded
     * again: it was answered "duplicate" for good.
     */
    @Test
    @DisplayName("a file that failed can be uploaded again, and is not called a duplicate")
    void aFailedFileCanBeUploadedAgain() throws IOException {
        upload("corrupt.fit");
        runPipelineUntilSettled();

        List<UploadResult> again = upload("corrupt.fit");

        assertThat(again).singleElement()
                .satisfies(result -> assertThat(result.outcome()).isEqualTo(UploadResult.Outcome.QUEUED));
    }

    @Test
    @DisplayName("one bad file in a batch does not stop the good ones")
    void batchToleratesOneBadFile() throws IOException {
        List<UploadResult> results = upload("running.fit", "corrupt.fit", "cycling-no-power.fit");
        assertThat(results).hasSize(3);
        runPipelineUntilSettled();

        List<ImportJobView> jobs = importJobs.recentFor(athleteId);
        assertThat(jobs).hasSize(3);
        assertThat(jobs).filteredOn(job -> job.status().equals("COMPLETED")).hasSize(2);
        assertThat(jobs).filteredOn(job -> job.status().equals("FAILED")).hasSize(1);

        // Each finished import carries the start of its own workout, read from the database (04/10:
        // the day of the run under the file name, beside the day of the upload); the failed one has none.
        for (ImportJobView job : jobs) {
            if (job.activityId() == null) {
                assertThat(job.workoutAt()).as(job.filename()).isNull();
            } else {
                assertThat(job.workoutAt()).as(job.filename()).isEqualTo(jdbc.queryForObject(
                        "SELECT start_time FROM activities WHERE id = ? AND user_id = ?",
                        java.sql.Timestamp.class, job.activityId(), athleteId).toInstant());
            }
        }
    }

    @Test
    @DisplayName("a device without a power meter stores nulls, not zeros")
    void missingMetricsStayNull() throws IOException {
        upload("cycling-no-power.fit");
        runPipelineUntilSettled();
        Integer withPower = jdbc.queryForObject(
                "SELECT count(*) FROM telemetry_samples WHERE user_id = ? AND power_w IS NOT NULL",
                Integer.class, athleteId);
        assertThat(withPower).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT avg_power_w FROM activities WHERE user_id = ?", Integer.class, athleteId)).isNull();
    }

    /**
     * <b>Un file dal «+» di un allenamento si unisce a lui</b> (13/10), anche quando i due non si cercherebbero da soli:
     * un trail scritto a mano adesso, e un {@code .FIT} di un altro giorno. Senza il legame il file diventava un secondo
     * allenamento; con il legame la riga resta quella, con i numeri dell'orologio e la sua telemetria. E un id che non
     * e' dell'atleta non lega niente: il file fa la sua strada di sempre.
     */
    @Test
    @DisplayName("un file caricato dal «+» di un allenamento si unisce a quello, anche in un altro giorno")
    void aFileForOneWorkoutJoinsIt() throws IOException {
        UUID written = UUID.randomUUID();
        jdbc.update("INSERT INTO activities (id, user_id, source, start_time, sport_type, duration_s, distance_m)"
                + " VALUES (?, ?, 'MANUAL', now() - interval '1 hour', 'TRAIL', 2029, 6000)", written, athleteId);

        assertThat(uploadService.queueOnto(athleteId, new UploadedFile("running.fit",
                Files.readAllBytes(FIXTURES.resolve("running.fit"))), written).outcome())
                .isEqualTo(UploadResult.Outcome.QUEUED);
        runPipelineUntilSettled();

        assertThat(jdbc.queryForObject("SELECT count(*) FROM activities WHERE user_id = ?", Integer.class, athleteId))
                .as("un allenamento solo").isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT avg_hr FROM activities WHERE id = ?", Integer.class, written))
                .as("con il battito dell'orologio").isEqualTo(155);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM telemetry_samples WHERE activity_id = ?", Integer.class,
                written)).as("e la sua telemetria").isEqualTo(1800);
    }

    @Test
    @DisplayName("un id che non e' dell'atleta non lega il file a niente")
    void aStrangersWorkoutTakesNothing() throws IOException {
        UUID stranger = users.createAccount("other-" + UUID.randomUUID() + "@example.com",
                passwordEncoder.encode("correct horse battery staple"), "Other", Instant.now(), Accent.DEFAULT,
                LocalDate.of(1990, 4, 2)).id();
        UUID theirs = UUID.randomUUID();
        jdbc.update("INSERT INTO activities (id, user_id, source, start_time, sport_type, duration_s)"
                + " VALUES (?, ?, 'MANUAL', now() - interval '1 hour', 'TRAIL', 2029)", theirs, stranger);

        uploadService.queueOnto(athleteId, new UploadedFile("running.fit",
                Files.readAllBytes(FIXTURES.resolve("running.fit"))), theirs);
        runPipelineUntilSettled();

        assertThat(jdbc.queryForObject("SELECT avg_hr FROM activities WHERE id = ?", Integer.class, theirs))
                .as("l'allenamento dell'altro non cambia").isNull();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM activities WHERE user_id = ?", Integer.class, athleteId))
                .as("il file e' un allenamento dell'atleta, come sempre").isEqualTo(1);
    }

    private List<UploadResult> upload(String... fixtureNames) throws IOException {
        List<UploadedFile> files = new ArrayList<>();
        for (String name : fixtureNames) {
            files.add(new UploadedFile(name, Files.readAllBytes(FIXTURES.resolve(name))));
        }
        return uploadService.queue(athleteId, files);
    }

    private void runPipelineUntilSettled() {
        await().atMost(Duration.ofSeconds(60))
                .pollInterval(Duration.ofMillis(200))
                .untilAsserted(() -> {
                    poller.pollQueue();
                    assertThat(importJobs.recentFor(athleteId)).noneMatch(ImportJobView::active);
                });
    }
}
