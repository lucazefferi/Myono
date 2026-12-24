package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Instant;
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
 * The boxes «Braccio singolo» / «Gamba singola» ticked before 23/12 reach the schedule (V301, Luca: «Scheda deve memorizzare
 * braccio singolo e metterlo già di default alla prossima esecuzione»), on the real PostgreSQL: the last workout of each
 * exercise of a schedule decides, a swap for today does not count, and a schedule that already says so stays as it is.
 */
@SpringBootTest
@RequiresDocker
class TheScheduleRemembersOneSideIT extends DatabaseIntegrationTestBase {

    private static final Path MIGRATION =
            Path.of("src/main/resources/db/migration/V301__the_schedule_remembers_one_arm_or_one_leg.sql");

    @Autowired private JdbcTemplate jdbc;

    @Test
    @DisplayName("l'ultima seduta di ogni esercizio decide, e un esercizio sostituito per oggi non conta")
    void theLastWorkoutDecides() throws Exception {
        UUID athlete = ItUsers.insert(jdbc, "lato");
        UUID card = UUID.randomUUID();
        jdbc.update("INSERT INTO training_plans (id, user_id, name) VALUES (?, ?, 'Braccia')", card, athlete);
        UUID raises = exercise(card, 1, "Alzate laterali ai cavi");
        UUID curls = exercise(card, 2, "Curl con manubri");
        UUID pushDown = exercise(card, 3, "Push down");
        UUID before = session(athlete, "2026-12-20T17:00:00Z");
        UUID last = session(athlete, "2026-12-23T17:00:00Z");
        log(before, raises, false, null);
        log(last, raises, true, null);
        log(before, curls, true, null);
        log(last, curls, false, null);
        log(last, pushDown, true, "Push down con corda");

        String sql = Files.readString(MIGRATION, StandardCharsets.UTF_8);
        String update = sql.substring(sql.indexOf("UPDATE training_plan_exercises"), sql.lastIndexOf(';'));
        jdbc.update(update + " AND e.plan_id = ?", card);

        assertThat(single(raises)).as("spuntata nell'ultima seduta").isTrue();
        assertThat(single(curls)).as("spuntata una volta, tolta nell'ultima").isFalse();
        assertThat(single(pushDown)).as("spuntata su un esercizio messo al suo posto per oggi").isFalse();
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    private UUID exercise(UUID card, int position, String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO training_plan_exercises (id, plan_id, position, name) VALUES (?, ?, ?, ?)",
                id, card, position, name);
        return id;
    }

    private UUID session(UUID athlete, String startedAt) {
        UUID id = UUID.randomUUID();
        Instant start = Instant.parse(startedAt);
        jdbc.update("INSERT INTO workout_sessions (id, user_id, plan_name, started_at, finished_at) VALUES (?, ?, 'Braccia', ?, ?)",
                id, athlete, Timestamp.from(start), Timestamp.from(start.plusSeconds(3600)));
        return id;
    }

    private void log(UUID session, UUID planExercise, boolean single, String swappedFrom) {
        jdbc.update("""
                INSERT INTO workout_exercise_notes (id, session_id, plan_exercise_id, position, exercise_name, single_limb, replaced_from)
                VALUES (?, ?, ?, 1, 'Esercizio', ?, ?)
                """, UUID.randomUUID(), session, planExercise, single, swappedFrom);
    }

    private boolean single(UUID planExercise) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT single_limb FROM training_plan_exercises WHERE id = ?", Boolean.class, planExercise));
    }
}
