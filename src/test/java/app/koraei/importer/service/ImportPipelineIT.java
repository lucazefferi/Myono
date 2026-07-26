package app.koraei.importer.service;

import app.koraei.DatabaseIntegrationTestBase;
import app.koraei.RequiresDocker;
import app.koraei.importer.dto.ImportJobView;
import app.koraei.importer.dto.UploadResult;
import app.koraei.user.service.UserService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;


/**
 * End-to-end coverage of the import pipeline (spec §13.3): upload, queue, parse, store.
 *
 * <p>Runs against the real TimescaleDB image, so the telemetry insert really goes into the
 * hypertable and the deduplication constraint is really enforced — the two things a mocked test
 * would have quietly skipped.
 */
@SpringBootTest
@RequiresDocker
class ImportPipelineIT extends DatabaseIntegrationTestBase {

    private static final Path FIXTURES = Path.of("src/test/resources/fixtures");

    @Autowired
    private UploadService uploadService;

    @Autowired
    private ImportJobPoller poller;

    @Autowired
    private ImportJobService importJobs;

    @Autowired
    private UserService users;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbc;

    private UUID athleteId;

    @BeforeEach
    void createAthlete() {
        jdbc.update("DELETE FROM users");
        athleteId = users.createAccount(
                "importer-" + UUID.randomUUID() + "@example.com",
                passwordEncoder.encode("correct horse battery staple"),
                "Test Athlete",
                Instant.now());
    }

    @Test
    @DisplayName("an uploaded file becomes an activity with all its telemetry")
    void importsActivityAndTelemetry() throws IOException {
        List<UploadResult> results = upload("running.fit");

        assertThat(results).singleElement()
                .satisfies(result -> assertThat(result.outcome()).isEqualTo(UploadResult.Outcome.QUEUED));

        runPipelineUntilSettled();

        // The fixture is a 30-minute run: one sample per second.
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

        // The fixture has heart-rate data, so a score must exist; the exact value is covered by
        // the calculator's own unit tests.
        assertThat(load).isNotNull().isPositive();
    }

    @Test
    @DisplayName("uploading the same file twice imports it once")
    void isIdempotent() throws IOException {
        upload("running.fit");
        runPipelineUntilSettled();

        List<UploadResult> second = upload("running.fit");

        // Re-uploading is a normal thing to do when importing history in batches, so it must be
        // harmless rather than an error (spec RF-05).
        assertThat(second).singleElement()
                .satisfies(result -> assertThat(result.outcome()).isEqualTo(UploadResult.Outcome.DUPLICATE));

        Integer activities = jdbc.queryForObject(
                "SELECT count(*) FROM activities WHERE user_id = ?", Integer.class, athleteId);
        assertThat(activities).isEqualTo(1);
    }

    @Test
    @DisplayName("a corrupt file fails its own job and leaves no partial data")
    void corruptFileFailsCleanly() throws IOException {
        upload("corrupt.fit");
        runPipelineUntilSettled();

        assertThat(importJobs.recentFor(athleteId)).singleElement()
                .satisfies(job -> {
                    assertThat(job.status()).isEqualTo("FAILED");
                    // The athlete gets a sentence they can act on, never a stack trace (RF-06).
                    assertThat(job.errorMessage()).isNotNull().doesNotContain("Exception");
                });

        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM activities WHERE user_id = ?", Integer.class, athleteId)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM telemetry_samples WHERE user_id = ?", Integer.class, athleteId)).isZero();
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
    }

    @Test
    @DisplayName("a device without a power meter stores nulls, not zeros")
    void missingMetricsStayNull() throws IOException {
        upload("cycling-no-power.fit");
        runPipelineUntilSettled();

        Integer withPower = jdbc.queryForObject(
                "SELECT count(*) FROM telemetry_samples WHERE user_id = ? AND power_w IS NOT NULL",
                Integer.class, athleteId);

        // Storing zero would look like real data and drag the athlete's averages down.
        assertThat(withPower).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT avg_power_w FROM activities WHERE user_id = ?", Integer.class, athleteId)).isNull();
    }

    private List<UploadResult> upload(String... fixtureNames) throws IOException {
        List<org.springframework.web.multipart.MultipartFile> files = new java.util.ArrayList<>();
        for (String name : fixtureNames) {
            files.add(new MockMultipartFile(
                    "files", name, "application/octet-stream", Files.readAllBytes(FIXTURES.resolve(name))));
        }
        return uploadService.queue(athleteId, files);
    }

    /**
     * Drives the poller until no job is left queued or running.
     *
     * <p>Polling the state rather than sleeping a fixed interval keeps the test fast when work
     * finishes quickly and stable when the container is slow.
     */
    private void runPipelineUntilSettled() {
        await().atMost(Duration.ofSeconds(60))
                .pollInterval(Duration.ofMillis(200))
                .untilAsserted(() -> {
                    poller.pollQueue();
                    assertThat(importJobs.hasActiveJobs(athleteId)).isFalse();
                });
    }
}
