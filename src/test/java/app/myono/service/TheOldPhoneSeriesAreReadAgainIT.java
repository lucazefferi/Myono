package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.dto.NewActivity;
import app.myono.dto.ParsedSample;
import app.myono.model.Activity;
import app.myono.repository.TelemetryBatchWriter;
import app.myono.repository.TelemetryQueryRepository;

/**
 * V297 on the real database (17/12, Luca: «È sempre uguale a prima...»): a phone's series read again after the 13/12 carries
 * the distance besides the heart rate, and V295 took it for a watch's - it was never asked again. The migration marks it as
 * the phone's, so the phone reads it again with the rule of the blocks; a file's series and one with a real pace stay.
 */
@SpringBootTest
@RequiresDocker
class TheOldPhoneSeriesAreReadAgainIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ActivityService service;
    @Autowired private TelemetryIntake intake;
    @Autowired private TelemetryQueryRepository telemetry;
    @Autowired private TelemetryBatchWriter writer;

    private UUID run(UUID athlete, Instant start, String source, boolean withSpeed) {
        UUID id = service.createWithResult(athlete, new NewActivity(start, "RUNNING", 600, 600, 2000.0, 150, 170, 300.0,
                null, null, 86, null, null, 20.0, UUID.randomUUID().toString(), source), null).activityId();
        List<ParsedSample> samples = new ArrayList<>();
        for (int second = 0; second <= 600; second += 10) {
            samples.add(new ParsedSample(start.plusSeconds(second), 150, withSpeed ? 3.3f : null, withSpeed ? 303f : null,
                    null, null, 210f, second * 3.3f));
        }
        writer.write(id, athlete, samples);
        return id;
    }

    @Test
    @DisplayName("la serie del telefono con battito e distanza si rilegge; quella di un file e quella con il passo no")
    void theDroppedChunksAreAskedAgain() throws Exception {
        jdbc.update("DELETE FROM users");
        UUID athlete = app.myono.ItUsers.insert(jdbc, "serie");
        Instant start = Instant.now().minus(2, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS);
        UUID phone = run(athlete, start, "HEALTHKIT", false);
        UUID file = run(athlete, start.minus(1, ChronoUnit.DAYS), Activity.SOURCE_FIT_UPLOAD, false);
        UUID paced = run(athlete, start.minus(2, ChronoUnit.DAYS), "HEALTHKIT", true);
        assertThat(intake.wantingSeries(athlete, List.of(phone, file, paced))).as("prima della V297").isEmpty();

        String sql = new ClassPathResource("db/migration/V297__the_phones_series_with_a_distance.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        jdbc.execute(sql.substring(sql.indexOf("UPDATE activities")));

        assertThat(telemetry.isPhoneHeart(phone, athlete)).isTrue();
        assertThat(telemetry.isPhoneHeart(file, athlete)).as("un .FIT").isFalse();
        assertThat(telemetry.isPhoneHeart(paced, athlete)).as("con il passo vero").isFalse();
        assertThat(intake.wantingSeries(athlete, List.of(phone, file, paced))).containsExactly(phone);
        assertThat(intake.hasSeries(athlete, phone)).as("uno screen ci aggiunge le sue linee").isFalse();

        List<ParsedSample> blocks = new ArrayList<>();
        for (int second = 0; second <= 600; second += 10) {
            blocks.add(new ParsedSample(start.plusSeconds(second), 150, second % 240 == 120 ? 3.1f : null,
                    second % 240 == 120 ? 322.6f : null, null, null, 210f, second * 3.1f));
        }
        assertThat(intake.acceptFromThePhone(athlete, phone, start, 600, blocks).outcome())
                .isEqualTo(TelemetryIntake.Outcome.WRITTEN);
        assertThat(telemetry.isPhoneInBlocks(phone, athlete)).isTrue();
        assertThat(intake.wantingSeries(athlete, List.of(phone))).as("riletta una volta").isEmpty();
    }

    @Test
    @DisplayName("una serie del telefono con il battito e il riepilogo senza media si rilegge, e ne prende la media")
    void theHeartRateOfTheSeriesIsAskedFor() {
        jdbc.update("DELETE FROM users");
        UUID athlete = app.myono.ItUsers.insert(jdbc, "battito");
        Instant start = Instant.now().minus(2, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS);
        UUID run = service.createWithResult(athlete, new NewActivity(start, "RUNNING", 600, 600, 2000.0, null, null,
                300.0, null, null, 86, null, null, null, UUID.randomUUID().toString(), "HEALTHKIT"), null).activityId();
        List<ParsedSample> samples = new ArrayList<>();
        for (int second = 0; second <= 600; second += 10) {
            samples.add(new ParsedSample(start.plusSeconds(second), second < 300 ? 140 : 170, null, null, null, null,
                    210f, second * 3.3f));
        }
        assertThat(intake.acceptFromThePhone(athlete, run, start, 600, samples).outcome())
                .isEqualTo(TelemetryIntake.Outcome.WRITTEN);

        // 21/12: Garmin Connect writes the heart rate to the phone's store as readings, not on the workout.
        assertThat(telemetry.heartOf(run, athlete)).contains(new TelemetryQueryRepository.Heart(155, 170));
        assertThat(telemetry.heartOf(run, UUID.randomUUID())).as("di un altro atleta").isEmpty();
        assertThat(intake.wantingSeries(athlete, List.of(run))).containsExactly(run);

        jdbc.update("UPDATE activities SET avg_hr = 155 WHERE id = ?", run);
        assertThat(intake.wantingSeries(athlete, List.of(run))).as("con la media").isEmpty();
    }
}
