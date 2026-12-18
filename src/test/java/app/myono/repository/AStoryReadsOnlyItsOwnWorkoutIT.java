package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The card a story shares reads one workout by its id (18/12, {@link ActivityQueryRepository#findOwned}), on a real
 * PostgreSQL: the athlete's own, and nobody else's with the same id.
 */
@SpringBootTest
@RequiresDocker
class AStoryReadsOnlyItsOwnWorkoutIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ActivityQueryRepository activities;

    @Test
    @DisplayName("l'allenamento si legge per id solo dal suo atleta")
    void onlyTheAthleteReadsIt() {
        jdbc.update("DELETE FROM users");
        UUID athlete = app.myono.ItUsers.insert(jdbc, "story-own");
        UUID other = app.myono.ItUsers.insert(jdbc, "story-other");
        UUID workout = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type, duration_s, calories)
                VALUES (?, ?, 'IN_APP', ?, now(), 'STRENGTH', 5635, 494)
                """, workout, athlete, UUID.randomUUID().toString());

        assertThat(activities.findOwned(athlete, workout)).hasValueSatisfying(found -> {
            assertThat(found.durationSeconds()).isEqualTo(5635);
            assertThat(found.calories()).isEqualTo(494);
        });
        assertThat(activities.findOwned(other, workout)).isEmpty();
    }
}
