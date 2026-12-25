package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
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
import app.myono.dto.WorkoutFires;

/**
 * The flames on an athlete's workout (V289, 14/12; anyone who may see it since 16/12), on a real PostgreSQL: who may give
 * one is decided inside the INSERT, and the flames of a page are counted and named in one query.
 */
@SpringBootTest
@RequiresDocker
class WorkoutFiresIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private FollowRepository follows;
    @Autowired private WorkoutFireRepository fires;

    private UUID workoutOf(UUID athlete) {
        UUID activity = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type, duration_s)
                VALUES (?, ?, 'FIT_UPLOAD', ?, ?, 'RUNNING', 600)
                """, activity, athlete, activity.toString(), Timestamp.from(Instant.parse("2026-12-13T07:00:00Z")));
        return activity;
    }

    private UUID named(String key, String name) {
        UUID athlete = ItUsers.insert(jdbc, key);
        jdbc.update("UPDATE users SET display_name = ? WHERE id = ?", name, athlete);
        return athlete;
    }

    @Test
    @DisplayName("come su Instagram: chi vede l'allenamento mette un flame, chi segue o no; un secondo tocco lo toglie")
    void whoeverSeesItGivesOne() {
        UUID marco = named("fire-marco", "Marco");
        UUID luca = named("fire-luca", "Luca");
        UUID stranger = named("fire-stranger", "Sconosciuto");
        UUID run = workoutOf(marco);

        assertThat(fires.give(luca, stranger, run)).as("l'allenamento non è dello sconosciuto").isFalse();
        assertThat(fires.give(marco, marco, run)).as("non a sé stessi").isFalse();
        assertThat(fires.give(luca, marco, run)).as("Luca non segue Marco, e lo vede lo stesso").isTrue();
        assertThat(fires.give(luca, marco, run)).as("una sola per persona").isFalse();

        assertThat(fires.of(luca, List.of(run)).get(run)).isEqualTo(new WorkoutFires(1, true, List.of()));
        assertThat(fires.take(luca, stranger, run)).as("si toglie solo dall'allenamento di chi l'ha fatto").isFalse();
        assertThat(fires.take(luca, marco, run)).isTrue();
        assertThat(fires.of(luca, List.of(run))).isEmpty();
    }

    @Test
    @DisplayName("chi non può vedere l'allenamento non mette un flame: nascosto a chi non segue, o un blocco")
    void notWhoMayNotSeeIt() {
        UUID marco = named("fire-hidden", "Marco");
        UUID luca = named("fire-hidden-viewer", "Luca");
        UUID run = workoutOf(marco);

        jdbc.update("UPDATE users SET workouts_hidden = TRUE WHERE id = ?", marco);
        assertThat(fires.give(luca, marco, run)).as("nascosto a chi non segue").isFalse();
        follows.follow(luca, marco);
        assertThat(fires.give(luca, marco, run)).as("chi segue lo vede").isTrue();
        fires.take(luca, marco, run);

        jdbc.update("INSERT INTO follow_blocks (user_id, blocked_id) VALUES (?, ?)", marco, luca);
        assertThat(fires.give(luca, marco, run)).as("bloccato dal proprietario").isFalse();
    }

    @Test
    @DisplayName("il conto e i nomi, i più recenti prima: chi non è attivo non conta, chi è bloccato conta senza nome")
    void theCountAndTheNames() {
        UUID marco = named("fire-owner", "Marco");
        UUID anna = named("fire-anna", "Anna");
        UUID luca = named("fire-me", "Luca");
        UUID gone = named("fire-gone", "Andato");
        UUID blocked = named("fire-blocked", "Bloccato");
        UUID run = workoutOf(marco);
        UUID ride = workoutOf(marco);
        int minute = 0;
        for (UUID giver : List.of(blocked, gone, anna, luca)) {
            follows.follow(giver, marco);
            fires.give(giver, marco, run);
            jdbc.update("UPDATE workout_fires SET created_at = ? WHERE activity_id = ? AND user_id = ?",
                    Timestamp.from(Instant.parse("2026-12-13T08:00:00Z").plusSeconds(60L * minute++)), run, giver);
        }
        jdbc.update("UPDATE users SET account_status = 'SUSPENDED' WHERE id = ?", gone);
        jdbc.update("INSERT INTO follow_blocks (user_id, blocked_id) VALUES (?, ?)", marco, blocked);

        WorkoutFires seenByMarco = fires.of(marco, List.of(run, ride)).get(run);
        assertThat(seenByMarco.count()).as("Luca, Anna e chi è bloccato; non chi ha l'account sospeso").isEqualTo(3);
        assertThat(seenByMarco.mine()).isFalse();
        assertThat(seenByMarco.names()).containsExactly("Luca", "Anna");
        assertThat(fires.of(marco, List.of(run, ride))).as("un allenamento senza flame non c'è").doesNotContainKey(ride);

        WorkoutFires seenByLuca = fires.of(luca, List.of(run)).get(run);
        assertThat(seenByLuca.mine()).isTrue();
        assertThat(seenByLuca.names()).as("Luca non è fra gli altri").containsExactly("Anna", "Bloccato");
    }

    @Test
    @DisplayName("un allenamento è di chi lo ha fatto, e di nessun altro")
    void aWorkoutBelongsToItsAthlete() {
        UUID marco = named("fire-owner", "Marco");
        UUID luca = named("fire-other", "Luca");
        UUID run = workoutOf(marco);

        assertThat(fires.isOf(marco, run)).isTrue();
        assertThat(fires.isOf(luca, run)).isFalse();
        assertThat(fires.isOf(marco, UUID.randomUUID())).isFalse();
    }

    @Test
    @DisplayName("un allenamento cancellato porta via i suoi flame")
    void aDeletedWorkoutTakesItsFlames() {
        UUID marco = named("fire-del-owner", "Marco");
        UUID luca = named("fire-del-me", "Luca");
        UUID run = workoutOf(marco);
        follows.follow(luca, marco);
        fires.give(luca, marco, run);

        jdbc.update("DELETE FROM activities WHERE id = ?", run);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM workout_fires WHERE activity_id = ?", Integer.class, run))
                .isZero();
    }
}
