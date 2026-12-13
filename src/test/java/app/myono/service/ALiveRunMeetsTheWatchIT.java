package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.dto.ParsedSample;
import app.myono.repository.TelemetryQueryRepository;
import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * La corsa registrata in Myono e l'orologio, sul database vero (13/12): il passo della registrazione e il battito che
 * arriva da Salute diventano una serie sola, in qualunque ordine arrivino, e l'allenamento chiede le serie al telefono
 * finche' ha soltanto il suo passo.
 */
@SpringBootTest
@RequiresDocker
class ALiveRunMeetsTheWatchIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TelemetryIntake intake;
    @Autowired private TelemetryQueryRepository telemetry;

    private UUID athlete;
    private UUID run;
    private Instant start;

    @BeforeEach
    void aRunRecordedInMyono() {
        jdbc.update("DELETE FROM users");
        athlete = ItUsers.insert(jdbc, "passo");
        run = UUID.randomUUID();
        start = Instant.now().minus(3, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS);
        jdbc.update("INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type, duration_s, "
                + "moving_time_s, distance_m, title, created_at) VALUES (?, ?, 'IN_APP', ?, ?, 'RUNNING', 600, 600, "
                + "1800, 'Corsa', now())", run, athlete, run.toString(), java.sql.Timestamp.from(start));
    }

    private ParsedSample paced(long second, float meters) {
        return new ParsedSample(start.plusSeconds(second), null, 3f, 1000f / 3f, null, null, null, meters, null, null,
                null);
    }

    private ParsedSample beat(long second, int heartRate) {
        return new ParsedSample(start.plusSeconds(second), heartRate, null, null, null, null, null, null, null, null,
                null);
    }

    @Test
    @DisplayName("prima il passo di Myono, poi il battito dell'orologio: una serie sola, con tutti e due")
    void theWatchJoinsTheRun() {
        assertThat(intake.acceptFromTheRun(athlete, run, start, 600, List.of(paced(0, 0), paced(10, 30), paced(20, 60)))
                .outcome()).isEqualTo(TelemetryIntake.Outcome.WRITTEN);
        assertThat(telemetry.isLive(run, athlete)).isTrue();
        assertThat(telemetry.wantingSeries(athlete, Set.of(run))).as("only its own pace: ask the phone").contains(run);

        assertThat(intake.accept(athlete, run, start, 600, List.of(beat(5, 140), beat(20, 150))).outcome())
                .isEqualTo(TelemetryIntake.Outcome.WRITTEN);

        List<ParsedSample> both = telemetry.samplesOf(run, athlete);
        assertThat(both).extracting(ParsedSample::time).containsExactly(start, start.plusSeconds(5),
                start.plusSeconds(10), start.plusSeconds(20));
        assertThat(both.get(1).heartRate()).isEqualTo(140);
        assertThat(both.get(1).distanceM()).isEqualTo(15f);
        assertThat(both.get(3).heartRate()).isEqualTo(150);
        assertThat(both.get(3).speedMs()).isEqualTo(3f);
        assertThat(telemetry.isLive(run, athlete)).isFalse();
        assertThat(telemetry.wantingSeries(athlete, Set.of(run))).as("joined: nothing more to ask").isEmpty();
        assertThat(intake.accept(athlete, run, start, 600, List.of(beat(30, 160))).outcome())
                .as("a second device keeps the first").isEqualTo(TelemetryIntake.Outcome.ALREADY_THERE);
    }

    @Test
    @DisplayName("prima il battito, poi il passo di Myono: si uniscono lo stesso")
    void theRunJoinsTheWatch() {
        intake.accept(athlete, run, start, 600, List.of(beat(5, 140)));

        assertThat(intake.acceptFromTheRun(athlete, run, start, 600, List.of(paced(0, 0), paced(10, 30))).outcome())
                .isEqualTo(TelemetryIntake.Outcome.WRITTEN);
        assertThat(telemetry.samplesOf(run, athlete)).extracting(ParsedSample::heartRate).containsExactly(null, 140, null);
    }
}
