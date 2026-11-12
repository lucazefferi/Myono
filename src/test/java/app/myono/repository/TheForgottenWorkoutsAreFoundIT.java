package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.dto.ForgottenWorkout;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Le sedute dimenticate aperte, trovate dal database vero (S-080, V118).
 *
 * <p>La query del giro che le chiude raggruppa le serie spuntate di ogni seduta aperta e guarda
 * l'ultima: un JOIN con una condizione nell'ON, un MAX su una colonna che può essere vuota e un
 * COALESCE nell'HAVING. Tre cose che un mock non esegue, e se una delle tre è sbagliata la seduta
 * di chi si sta allenando si chiude a metà - o quella dimenticata resta aperta per sempre.
 */
@SpringBootTest
@RequiresDocker
class TheForgottenWorkoutsAreFoundIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private WorkoutSessionRepository sessions;

    private final Instant now = Instant.now();
    private UUID athlete;

    @BeforeEach
    void anAthlete() {
        jdbc.update("DELETE FROM users");
        athlete = app.myono.ItUsers.insert(jdbc, "dimenticata");
    }

    private UUID session(Duration startedAgo, Duration finishedAgo) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO workout_sessions (id, user_id, plan_name, started_at, finished_at)
                VALUES (?, ?, 'Gambe', ?, ?)
                """, id, athlete, Timestamp.from(now.minus(startedAgo)),
                finishedAgo == null ? null : Timestamp.from(now.minus(finishedAgo)));
        return id;
    }

    private void set(UUID session, boolean completed, Duration tickedAgo) {
        UUID exercise = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO workout_exercise_notes (id, session_id, position, exercise_name)
                VALUES (?, ?, 1, 'Squat')
                """, exercise, session);
        jdbc.update("""
                INSERT INTO workout_set_logs (id, exercise_note_id, position, reps, completed, completed_at)
                VALUES (?, ?, 1, '8', ?, ?)
                """, UUID.randomUUID(), exercise, completed,
                tickedAgo == null ? null : Timestamp.from(now.minus(tickedAgo)));
    }

    @Test
    @DisplayName("idle two hours since the last ticked set, or since the start with none: found")
    void theIdleOnesAreFound() {
        UUID idleAfterASet = session(Duration.ofHours(5), null);
        set(idleAfterASet, true, Duration.ofHours(3));
        UUID nothingTicked = session(Duration.ofHours(3), null);
        set(nothingTicked, false, null);
        UUID stillGoing = session(Duration.ofHours(5), null);
        set(stillGoing, true, Duration.ofHours(4));
        set(stillGoing, true, Duration.ofMinutes(10));
        UUID justStarted = session(Duration.ofMinutes(30), null);
        UUID finished = session(Duration.ofHours(5), Duration.ofHours(4));
        set(finished, true, Duration.ofHours(4));

        assertThat(sessions.findForgotten(now.minus(Duration.ofHours(2)), PageRequest.of(0, 100)))
                .extracting(ForgottenWorkout::id)
                .containsExactly(idleAfterASet, nothingTicked);
        assertThat(justStarted).isNotNull();
    }
}
