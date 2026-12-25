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
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.dto.HealthWorkoutUpload;
import app.myono.dto.HealthWorkoutWindow;
import app.myono.dto.NewActivity;
import app.myono.event.ActivityChangedEvent;
import app.myono.event.ActivityImportedEvent;

/**
 * Due app che scrivono la stessa corsa nello stesso telefono sono un allenamento solo, sul
 * PostgreSQL vero.
 *
 * <p>Luca, 25/09: <i>«se la persona che usa Health Connect o Health Kit collega più applicazioni a
 * scrivere su quel database condiviso, quali dati va a prendere? Va a prenderli tutti? Quindi poi
 * duplica gli allenamenti?»</i>. Qui, e non con i mock, perché la domanda è anche sul vincolo:
 * {@code uq_activity_sources_activity_provider} (V89) ammette un'osservazione per fonte per
 * allenamento, e la seconda app si unisce senza la sua. Se il servizio ne scrivesse una, questa prova
 * finirebbe su quell'indice. E perché la cancellazione e la ricostruzione sono SQL.
 */
@SpringBootTest
@RecordApplicationEvents
@RequiresDocker
class OnePhoneTwoAppsIsOneWorkoutIT extends DatabaseIntegrationTestBase {

    private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    private static final Instant RAN = NOW.minus(Duration.ofDays(1));

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private HealthWorkoutService phone;
    @Autowired
    private ActivityService activities;
    @Autowired
    private ApplicationEvents events;
    @Autowired
    private app.myono.repository.HealthConsentRepository consents;

    /**
     * L'atleta che ha detto sì alla conferma degli allenamenti: dal taglio 9 (27/09, D6) il consenso tenuto dal server è il
     * cancello di ogni caricamento, e prima il caricamento lo scriveva da sé.
     */
    private UUID agreed(String tag) {
        UUID athlete = ItUsers.insert(jdbc, tag);
        consents.grant(athlete, app.myono.repository.HealthConsentRepository.WORKOUTS, NOW);
        return athlete;
    }

    @Test
    @DisplayName("Garmin e un'altra app nello stesso Health Connect: una corsa, rimandata non cambia niente, cancellata non lascia niente")
    void oneRunFromTwoApps() {
        UUID athlete = agreed("due-app");
        HealthWorkoutUpload both = upload(garmin(), otherApp());

        phone.save(athlete, both, window());

        assertThat(count("activities", athlete)).as("una corsa, non due").isEqualTo(1);
        assertThat(jdbc.queryForList("SELECT external_id FROM activity_sources WHERE user_id = ?",
                String.class, athlete))
                .as("un'osservazione del telefono, quella arrivata per prima")
                .containsExactly("hc-garmin");
        assertThat(jdbc.queryForObject("SELECT avg_power_w FROM activities WHERE user_id = ?",
                Integer.class, athlete))
                .as("la potenza che solo l'altra app aveva")
                .isEqualTo(250);
        assertThat(jdbc.queryForList(
                "SELECT source || ':' || lap_index || ':' || elapsed_s FROM activity_laps WHERE user_id = ? ORDER BY lap_index",
                String.class, athlete))
                .as("i lap che solo l'altra app aveva, con la fonte che li ha portati")
                .containsExactly("HEALTH_CONNECT:1:1300.0", "HEALTH_CONNECT:2:1290.0");
        Instant touched = jdbc.queryForObject("SELECT updated_at FROM activities WHERE user_id = ?",
                java.sql.Timestamp.class, athlete).toInstant();

        events.clear();
        phone.save(athlete, both, window());

        assertThat(count("activities", athlete)).isEqualTo(1);
        assertThat(count("activity_sources", athlete)).isEqualTo(1);
        assertThat(count("activity_laps", athlete)).as("i lap non si riscrivono").isEqualTo(2);
        assertThat(events.stream(ActivityImportedEvent.class).count()
                + events.stream(ActivityChangedEvent.class).count())
                .as("la sincronizzazione dopo non annuncia niente")
                .isZero();
        assertThat(jdbc.queryForObject("SELECT updated_at FROM activities WHERE user_id = ?",
                java.sql.Timestamp.class, athlete).toInstant())
                .as("e non scrive niente")
                .isEqualTo(touched);

        activities.deleteAllFromSource(athlete, "HEALTHKIT");
        activities.deleteAllFromSource(athlete, "HEALTH_CONNECT");

        assertThat(count("activities", athlete)).isZero();
        assertThat(count("activity_sources", athlete)).isZero();
        assertThat(count("activity_laps", athlete)).isZero();
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    @Test
    @DisplayName("con un orologio collegato: la sua corsa accoglie le due app, e cancellato il telefono torna quella dell'orologio")
    void theWatchRunKeepsItsOwnNumbers() {
        UUID athlete = agreed("due-app-orologio");
        activities.create(athlete, new NewActivity(RAN, "RUNNING", 2700, 2640, 8_030.0, 151, 176, null,
                null, null, null, null, 610, null, "st-1", "WATCH"));

        phone.save(athlete, upload(garmin(), otherApp()), window());

        assertThat(count("activities", athlete)).isEqualTo(1);
        assertThat(jdbc.queryForList(
                "SELECT provider FROM activity_sources WHERE user_id = ? ORDER BY provider",
                String.class, athlete))
                .containsExactly("HEALTH_CONNECT", "WATCH");
        assertThat(count("activity_laps", athlete))
                .as("la corsa dell'orologio non aveva lap: prende quelli del telefono")
                .isEqualTo(2);

        activities.deleteAllFromSource(athlete, "HEALTHKIT");
        activities.deleteAllFromSource(athlete, "HEALTH_CONNECT");

        assertThat(jdbc.queryForMap("""
                SELECT source, distance_m::int AS metres, avg_power_w, calories
                  FROM activities WHERE user_id = ?""", athlete))
                .as("la corsa resta, con la voce e i numeri dell'orologio, e senza la potenza del telefono")
                .containsEntry("source", "WATCH")
                .containsEntry("metres", 8030)
                .containsEntry("avg_power_w", null)
                .containsEntry("calories", 610);
        assertThat(jdbc.queryForList("SELECT provider FROM activity_sources WHERE user_id = ?",
                String.class, athlete))
                .containsExactly("WATCH");
        assertThat(count("activity_laps", athlete))
                .as("e i lap del telefono se ne vanno con lui, anche se la corsa resta")
                .isZero();
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    private int count(String table, UUID athlete) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table + " WHERE user_id = ?", Integer.class,
                athlete);
    }

    /** Garmin Connect: la corsa, senza potenza. */
    private static HealthWorkoutUpload.Workout garmin() {
        return new HealthWorkoutUpload.Workout("hc-garmin", "Corsa", RAN, RAN.plusSeconds(2700), "RUNNING",
                2640, 8_000.0, 150, 175, null, null, 170.0, 40.0, 500, null);
    }

    /** Un'altra app, avviata due minuti dopo: la stessa corsa, con la potenza e due lap. */
    private static HealthWorkoutUpload.Workout otherApp() {
        return new HealthWorkoutUpload.Workout("hc-other-app", "Morning Run", RAN.plusSeconds(120),
                RAN.plusSeconds(2710), "RUNNING", 2530, 7_950.0, 149, 176, 250, 480, 170.0, 38.0, 520,
                List.of(new HealthWorkoutUpload.Lap(1300.0, 4_000.0), new HealthWorkoutUpload.Lap(1290.0, 3_950.0)));
    }

    private static HealthWorkoutUpload upload(HealthWorkoutUpload.Workout... workouts) {
        return new HealthWorkoutUpload("ticket", true, "HEALTH_CONNECT", List.of(workouts));
    }

    private static HealthWorkoutWindow window() {
        return new HealthWorkoutWindow(NOW.minus(Duration.ofDays(30)), NOW);
    }
}
