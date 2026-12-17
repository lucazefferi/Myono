package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.dto.NewActivity;
import app.myono.dto.ParsedSample;
import app.myono.dto.RunningForm;
import app.myono.model.Activity;
import app.myono.model.TelemetryMetric;
import app.myono.repository.ActivityRepository;
import app.myono.repository.TelemetryQueryRepository;

/**
 * I grafici di uno screenshot e quelli di un orologio, sul database vero (14/10).
 *
 * <p>SQL nuovo in quattro posti - le tre colonne della dinamica nelle letture, il segno della stima sulla riga, la
 * cancellazione della stima, le tre medie sull'allenamento - e la migrazione V163 che li porta: provati qui, non contro
 * un mock. Luca: <i>«deve ricreare qualsiasi grafico gli venga caricato o sincronizzato come coi file fit»</i>.
 */
@SpringBootTest
@RequiresDocker
class AWatchReplacesTheChartsOfAScreenshotIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ActivityService service;
    @Autowired private ActivityRepository activities;
    @Autowired private TelemetryIntake intake;
    @Autowired private TelemetryQueryRepository telemetry;

    private UUID athlete;
    private UUID workout;
    private Instant start;

    @BeforeEach
    void aRunReadFromAPhoto() {
        jdbc.update("DELETE FROM users");
        athlete = app.myono.ItUsers.insert(jdbc, "dinamica");
        start = Instant.now().minus(2, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS);
        workout = service.createWithResult(athlete, new NewActivity(start, "RUNNING", 600, 600, 2000.0, 150, 170, 300.0,
                null, null, 86, null, null, 20.0, UUID.randomUUID().toString(), Activity.SOURCE_PHOTO), null).activityId();
    }

    private List<ParsedSample> readings(int heartRate, Float oscillation) {
        List<ParsedSample> samples = new ArrayList<>();
        for (int second = 0; second <= 600; second += 10) {
            samples.add(new ParsedSample(start.plusSeconds(second), heartRate, 3.3f, 303f, null, 86, null, null,
                    oscillation, oscillation == null ? null : 7.8f, oscillation == null ? null : 245));
        }
        return samples;
    }

    private Integer count() {
        return jdbc.queryForObject("SELECT count(*) FROM telemetry_samples WHERE activity_id = ?", Integer.class, workout);
    }

    @Test
    @DisplayName("la stima si scrive e lo dice; il .FIT la sostituisce; una stima dopo non tocca il .FIT")
    void theWatchWins() {
        assertThat(intake.acceptEstimate(athlete, workout, start, 600, readings(140, 84f)).outcome())
                .isEqualTo(TelemetryIntake.Outcome.WRITTEN);
        assertThat(telemetry.isEstimate(workout, athlete)).isTrue();
        assertThat(telemetry.readSeries(workout, athlete, TelemetryMetric.VERTICAL_OSCILLATION))
                .extracting(TelemetryQueryRepository.Sample::value).first().isEqualTo(84.0);

        assertThat(intake.accept(athlete, workout, start, 600, readings(160, null)).outcome())
                .isEqualTo(TelemetryIntake.Outcome.WRITTEN);
        assertThat(telemetry.isEstimate(workout, athlete)).as("ora e' dell'orologio").isFalse();
        assertThat(count()).as("una serie sola, la sua").isEqualTo(61);
        assertThat(telemetry.readSeries(workout, athlete, TelemetryMetric.HEART_RATE))
                .extracting(TelemetryQueryRepository.Sample::value).containsOnly(160.0);

        assertThat(intake.acceptEstimate(athlete, workout, start, 600, readings(120, 90f)).outcome())
                .isEqualTo(TelemetryIntake.Outcome.ALREADY_THERE);
        assertThat(telemetry.readSeries(workout, athlete, TelemetryMetric.HEART_RATE))
                .extracting(TelemetryQueryRepository.Sample::value).containsOnly(160.0);
    }

    /**
     * Il battito del telefono non prende più il posto intero (17/12, Luca: «Perché di nuovo non mostra i grafici
     * importati?»): lo screen ci aggiunge le sue linee con il battito misurato, il telefono non rilegge quell'allenamento, e
     * il .FIT dopo li sostituisce tutti e due.
     */
    @Test
    @DisplayName("battito del telefono, poi lo screen con le sue linee, poi il .FIT che prende il posto di tutti e due")
    void thePhonesHeartRateLeavesRoomForTheCharts() {
        List<ParsedSample> heart = new ArrayList<>();
        for (int second = 0; second <= 600; second += 5) {
            heart.add(new ParsedSample(start.plusSeconds(second), 150, null, null, null, null, null, null));
        }
        assertThat(intake.acceptFromThePhone(athlete, workout, start, 600, heart).outcome())
                .isEqualTo(TelemetryIntake.Outcome.WRITTEN);
        assertThat(telemetry.isPhoneHeart(workout, athlete)).isTrue();
        assertThat(telemetry.isPhoneInBlocks(workout, athlete)).as("letta con i blocchi (V296)").isTrue();
        assertThat(intake.wantingSeries(athlete, List.of(workout))).as("non si rilegge").isEmpty();
        jdbc.update("UPDATE activities SET series_phone_blocks = false WHERE id = ?", workout);
        assertThat(intake.wantingSeries(athlete, List.of(workout))).as("una serie del telefono di prima si rilegge")
                .containsExactly(workout);
        jdbc.update("UPDATE activities SET series_phone_blocks = true WHERE id = ?", workout);
        assertThat(intake.hasSeries(athlete, workout)).as("lo screen ne legge i grafici").isFalse();

        assertThat(intake.acceptEstimate(athlete, workout, start, 600, readings(120, 84f)).outcome())
                .isEqualTo(TelemetryIntake.Outcome.WRITTEN);
        assertThat(count()).as("una riga per lettura del telefono").isEqualTo(121);
        assertThat(telemetry.readSeries(workout, athlete, TelemetryMetric.HEART_RATE))
                .extracting(TelemetryQueryRepository.Sample::value).as("il battito misurato").containsOnly(150.0);
        assertThat(telemetry.readSeries(workout, athlete, TelemetryMetric.PACE))
                .extracting(TelemetryQueryRepository.Sample::value).as("il passo dello screen, senza buchi")
                .doesNotContainNull().contains(303.0);
        assertThat(intake.wantingSeries(athlete, List.of(workout))).as("il telefono non lo rilegge").isEmpty();

        assertThat(intake.accept(athlete, workout, start, 600, readings(160, null)).outcome())
                .isEqualTo(TelemetryIntake.Outcome.WRITTEN);
        assertThat(count()).isEqualTo(61);
        assertThat(telemetry.isPhoneHeart(workout, athlete)).isFalse();
        assertThat(telemetry.isEstimate(workout, athlete)).isFalse();
    }

    @Test
    @DisplayName("le tre medie della dinamica si scrivono sulla riga, e una misura che manca lascia quella che c'e'")
    void theRunningFormIsKept() {
        service.recordRunningForm(athlete, workout, new RunningForm(new BigDecimal("84.0"), new BigDecimal("7.8"), 245));
        service.recordRunningForm(athlete, workout, new RunningForm(new BigDecimal("86.5"), null, null));

        Activity row = activities.findByIdAndUserId(workout, athlete).orElseThrow();
        assertThat(row.getAvgVerticalOscillationMm()).isEqualByComparingTo("86.5");
        assertThat(row.getAvgVerticalRatio()).isEqualByComparingTo("7.80");
        assertThat(row.getAvgGroundContactMs()).isEqualTo(245);
    }
}
