package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.dto.ActivitySummary;
import app.myono.dto.HealthSeriesUpload;
import app.myono.dto.HealthWorkoutUpload;
import app.myono.dto.HealthWorkoutWindow;
import app.myono.repository.ActivityQueryRepository;

/**
 * Un allenamento del telefono porta la sua marca e, dopo, il suo battito, sul PostgreSQL vero (05/12, Luca: «Battito e
 * grafici da Salute strada A», «Etichetta myono+salute o myono+garmin, myono+suunto ecc»). Qui e non con i mock perché le
 * tre cose nuove sono SQL: la marca scritta in un'istruzione per il lotto (con il CHECK di V274), la targhetta letta dalla
 * query delle righe, e la domanda «quali aspettano ancora una serie».
 */
@SpringBootTest
@RequiresDocker
class APhoneWorkoutBringsItsBrandAndHeartRateIT extends DatabaseIntegrationTestBase {

    private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    private static final Instant RAN = NOW.minus(Duration.ofDays(1));

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private HealthWorkoutService phone;
    @Autowired
    private HealthSeriesService series;
    @Autowired
    private ActivityQueryRepository queries;
    @Autowired
    private ActivityService activities;
    @Autowired
    private app.myono.repository.HealthConsentRepository consents;

    @Test
    @DisplayName("la corsa di Garmin da Salute: «Garmin» sulla riga, il battito chiesto una volta e scritto, poi non più chiesto")
    void theBrandAndTheHeartRateOfAPhoneRun() {
        UUID athlete = ItUsers.insert(jdbc, "marca-battito");
        consents.grant(athlete, app.myono.repository.HealthConsentRepository.WORKOUTS, NOW);
        HealthWorkoutUpload garmin = upload(run("hk-garmin", "garmin"));

        phone.save(athlete, garmin, window());

        assertThat(jdbc.queryForObject("SELECT device_brand FROM activity_sources WHERE user_id = ?", String.class,
                athlete)).isEqualTo("garmin");
        assertThat(onlyRow(athlete).sourceKey()).isEqualTo("source.brand.garmin");

        // Un'app di prima rimanda la stessa corsa senza marca: la marca resta.
        var landed = phone.save(athlete, upload(run("hk-garmin", null)), window()).landedOn();
        assertThat(onlyRow(athlete).sourceKey()).isEqualTo("source.brand.garmin");

        assertThat(series.wanted(athlete, garmin, landed)).containsExactly("hk-garmin");
        var outcome = series.save(athlete, HealthSeriesUpload.ofHeartRate("t", "HEALTHKIT", "hk-garmin",
                List.of(0, 5, 10, 15), List.of(118, 131, 144, 150)), window());

        assertThat(outcome).isEqualTo(TelemetryIntake.Outcome.WRITTEN);
        assertThat(jdbc.queryForList("SELECT hr FROM telemetry_samples WHERE user_id = ? ORDER BY time",
                Integer.class, athlete)).containsExactly(118, 131, 144, 150);
        assertThat(series.wanted(athlete, garmin, landed)).as("una serie c'è: non si chiede più").isEmpty();

        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    @Test
    @DisplayName("la corsa dal vivo di Myono unita a quella di Garmin: «Myono+Garmin», e il battito sulla corsa unita")
    void aLiveRunMergedWithGarmin() {
        UUID athlete = ItUsers.insert(jdbc, "marca-unita");
        consents.grant(athlete, app.myono.repository.HealthConsentRepository.WORKOUTS, NOW);
        UUID live = activities.create(athlete, new app.myono.dto.NewActivity(RAN.minusSeconds(30), "RUNNING", 2760,
                2700, 7_950.0, null, null, null, null, null, null, null, null, null, UUID.randomUUID().toString(),
                app.myono.model.Activity.SOURCE_IN_APP));

        phone.save(athlete, upload(run("hk-garmin", "garmin")), window());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM activities WHERE user_id = ?", Integer.class, athlete))
                .as("una corsa sola").isEqualTo(1);
        assertThat(onlyRow(athlete).sourceKey()).isEqualTo("source.myono.garmin");
        series.save(athlete, HealthSeriesUpload.ofHeartRate("t", "HEALTHKIT", "hk-garmin", List.of(0, 5),
                List.of(120, 125)), window());
        assertThat(jdbc.queryForList("SELECT DISTINCT activity_id FROM telemetry_samples WHERE user_id = ?",
                UUID.class, athlete)).containsExactly(live);

        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    /**
     * The run of 13/12: a Myono run, a first app of the phone that wrote it to Health and got the observation, and Garmin's
     * copy folded in as a second app, with no observation. Its series was never asked for, every read «already here».
     */
    @Test
    @DisplayName("la copia di Garmin unita come seconda app del telefono: la sua serie si chiede e va sulla corsa di Myono")
    void aSecondAppsRunHasItsSeriesAskedFor() {
        UUID athlete = ItUsers.insert(jdbc, "seconda-app");
        consents.grant(athlete, app.myono.repository.HealthConsentRepository.WORKOUTS, NOW);
        UUID live = activities.create(athlete, new app.myono.dto.NewActivity(RAN.minusSeconds(30), "RUNNING", 2760,
                2700, 7_950.0, null, null, null, null, null, null, null, null, null, UUID.randomUUID().toString(),
                app.myono.model.Activity.SOURCE_IN_APP));
        phone.save(athlete, upload(run("hk-first-app", null)), window());

        HealthWorkoutUpload both = upload(run("hk-first-app", null), run("hk-garmin", "garmin"));
        var saved = phone.save(athlete, both, window());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM activity_sources WHERE user_id = ? AND external_id = ?",
                Integer.class, athlete, "hk-garmin")).as("una seconda app non ha un'osservazione sua").isZero();
        assertThat(saved.landedOn().get("hk-garmin").activityId()).isEqualTo(live);

        var asked = series.wanted(athlete, both, saved.landedOn());
        assertThat(asked).contains("hk-garmin");
        var outcome = series.save(athlete, HealthSeriesUpload.ofHeartRate("t", "HEALTHKIT", "hk-garmin",
                List.of(0, 5), List.of(130, 140)), window(), saved.landedOn().get("hk-garmin"));
        assertThat(outcome).isEqualTo(TelemetryIntake.Outcome.WRITTEN);
        assertThat(jdbc.queryForList("SELECT DISTINCT activity_id FROM telemetry_samples WHERE user_id = ?",
                UUID.class, athlete)).containsExactly(live);

        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    @Test
    @DisplayName("una marca che il CHECK non conosce non entra, nemmeno dal codice")
    void anUnknownBrandIsRefused() {
        UUID athlete = ItUsers.insert(jdbc, "marca-ignota");
        consents.grant(athlete, app.myono.repository.HealthConsentRepository.WORKOUTS, NOW);
        phone.save(athlete, upload(run("hk-other", null)), window());

        assertThat(onlyRow(athlete).sourceKey()).isEqualTo("source.healthkit");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update(
                "UPDATE activity_sources SET device_brand = 'com.garmin.connect' WHERE user_id = ?", athlete))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);

        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    private ActivitySummary onlyRow(UUID athlete) {
        List<ActivitySummary> rows = queries.findNewestMeasured(athlete, 5);
        assertThat(rows).hasSize(1);
        return rows.get(0);
    }

    private static HealthWorkoutUpload upload(HealthWorkoutUpload.Workout... workouts) {
        return new HealthWorkoutUpload("t", true, "HEALTHKIT", List.of(workouts));
    }

    private static HealthWorkoutUpload.Workout run(String id, String brand) {
        return new HealthWorkoutUpload.Workout(id, null, RAN, RAN.plusSeconds(2700), "RUNNING", 2640, 8_000.0, 150,
                172, null, null, null, null, 600, null, brand);
    }

    private static HealthWorkoutWindow window() {
        return new HealthWorkoutWindow(NOW.minus(Duration.ofDays(30)), NOW);
    }
}
