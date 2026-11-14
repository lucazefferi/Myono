package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;

/**
 * Gli allenamenti importati da Strava se ne vanno, tutti e solo loro (13/11, Luca: «Cancelliamoli»). Su un database vero,
 * perché la pulizia è la stessa strada del consenso ritirato e conta quello che il database fa: un allenamento solo di
 * Strava si cancella con il suo giro, e la seduta che chiudeva torna da fare; uno visto anche dal telefono resta, con i
 * numeri del telefono; uno importato prima delle fonti multiple (senza riga in {@code activity_sources}) si cancella; e un
 * atleta che con Strava non ha niente non perde niente.
 */
@SpringBootTest
@RequiresDocker
class TheStravaHistoryLeavesIT extends DatabaseIntegrationTestBase {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private StravaHistorySweep sweep;

    /** Una corsa di tanti giorni fa: giorni diversi, perché una seduta tornata da fare la chiude un'altra corsa del giorno. */
    private UUID activity(UUID athlete, String source, String externalId, int metres, int daysAgo) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type, distance_m)
                VALUES (?, ?, ?, ?, now() - make_interval(days => ?), 'RUNNING', ?)""", id, athlete, source, externalId,
                daysAgo, metres);
        return id;
    }

    private void seenBy(UUID athlete, UUID activity, String provider, String externalId, int metres, int quality) {
        jdbc.update("""
                INSERT INTO activity_sources (id, user_id, activity_id, provider, external_id, start_time, sport_type,
                                              distance_m, data_quality)
                SELECT gen_random_uuid(), user_id, id, ?, ?, start_time, sport_type, ?, ?
                  FROM activities WHERE id = ?""", provider, externalId, metres, quality, activity);
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    @Test
    @DisplayName("gli allenamenti solo di Strava se ne vanno, quelli visti anche dal telefono restano con i suoi numeri")
    void stravaLeaves() {
        UUID athlete = ItUsers.insert(jdbc, "strava-esce");
        UUID other = ItUsers.insert(jdbc, "strava-mai");

        UUID onlyStrava = activity(athlete, "STRAVA", "st-1", 8000, 3);
        seenBy(athlete, onlyStrava, "STRAVA", "st-1", 8000, 80);
        jdbc.update("""
                INSERT INTO activity_laps (user_id, activity_id, lap_index, elapsed_s, distance_m, source)
                VALUES (?, ?, 1, 300, 1000, 'STRAVA')""", athlete, onlyStrava);
        UUID planned = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO planned_sessions (id, user_id, sport_type, planned_on, status, done_activity_id)
                VALUES (?, ?, 'RUNNING', current_date - 3, 'DONE', ?)""", planned, athlete, onlyStrava);

        UUID shared = activity(athlete, "STRAVA", "st-2", 5230, 5);
        seenBy(athlete, shared, "STRAVA", "st-2", 5230, 80);
        seenBy(athlete, shared, "HEALTHKIT", "hk-2", 5000, 50);

        UUID legacy = activity(athlete, "STRAVA", "st-old", 6000, 7);
        UUID closedByLegacy = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO planned_sessions (id, user_id, sport_type, planned_on, status, done_activity_id)
                VALUES (?, ?, 'RUNNING', current_date - 7, 'DONE', ?)""", closedByLegacy, athlete, legacy);

        UUID phoneFirst = activity(athlete, "HEALTHKIT", "hk-4", 4100, 9);
        seenBy(athlete, phoneFirst, "HEALTHKIT", "hk-4", 4100, 50);
        seenBy(athlete, phoneFirst, "STRAVA", "st-4", 4200, 80);
        jdbc.update("""
                INSERT INTO activity_laps (user_id, activity_id, lap_index, elapsed_s, distance_m, source)
                VALUES (?, ?, 1, 400, 1000, 'STRAVA')""", athlete, phoneFirst);

        UUID untouched = activity(other, "HEALTHKIT", "hk-9", 4000, 3);
        seenBy(other, untouched, "HEALTHKIT", "hk-9", 4000, 50);

        sweep.sweep();

        assertThat(count("SELECT count(*) FROM activities WHERE id IN (?, ?)", onlyStrava, legacy))
                .as("l'allenamento solo di Strava e quello vecchio senza fonti se ne vanno").isZero();
        assertThat(jdbc.queryForObject(
                "SELECT source || ':' || distance_m::int FROM activities WHERE id = ?", String.class, shared))
                .as("quello visto anche dal telefono resta, con la voce e i numeri del telefono")
                .isEqualTo("HEALTHKIT:5000");
        assertThat(count("""
                SELECT (SELECT count(*) FROM activities WHERE source = 'STRAVA')
                     + (SELECT count(*) FROM activity_sources WHERE provider = 'STRAVA')
                     + (SELECT count(*) FROM activity_laps WHERE source = 'STRAVA')"""))
                .as("di Strava non resta niente").isZero();
        assertThat(jdbc.queryForObject(
                "SELECT status || ':' || coalesce(done_activity_id::text, '-') FROM planned_sessions WHERE id = ?",
                String.class, planned))
                .as("la seduta che chiudeva torna da fare").isEqualTo("PLANNED:-");
        assertThat(jdbc.queryForObject(
                "SELECT status || ':' || coalesce(done_activity_id::text, '-') FROM planned_sessions WHERE id = ?",
                String.class, closedByLegacy))
                .as("anche quella chiusa da una riga di prima delle fonti multiple").isEqualTo("PLANNED:-");
        assertThat(jdbc.queryForObject("SELECT source FROM activities WHERE id = ?", String.class, phoneFirst))
                .as("un allenamento del telefono che Strava aveva visto resta del telefono").isEqualTo("HEALTHKIT");
        assertThat(count("SELECT count(*) FROM activity_laps WHERE activity_id = ?", phoneFirst))
                .as("senza i giri che aveva portato Strava").isZero();
        assertThat(count("SELECT count(*) FROM activities WHERE id = ?", untouched))
                .as("un atleta senza Strava non perde niente").isEqualTo(1);

        sweep.sweep();
        assertThat(count("SELECT count(*) FROM activities WHERE user_id = ?", athlete))
                .as("una seconda volta non trova niente da togliere").isEqualTo(2);

        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", athlete, other);
    }
}
