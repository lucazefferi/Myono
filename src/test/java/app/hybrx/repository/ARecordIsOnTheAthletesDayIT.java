package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.RequiresDocker;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Scan S-045: il giorno di un record è quello dell'atleta, su un PostgreSQL vero.
 *
 * <p>Le query dei record facevano {@code AT TIME ZONE 'UTC'}, e la progressione leggeva il fuso del
 * contenitore: un 5 km corso all'1:30 del 23 settembre a Roma - le 23:30 UTC del 22 - era un record
 * del 22. {@code AT TIME ZONE} con un parametro è SQL che solo PostgreSQL può dire se funziona.
 */
@SpringBootTest
@RequiresDocker
class ARecordIsOnTheAthletesDayIT extends DatabaseIntegrationTestBase {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final Instant HALF_PAST_ONE_IN_ROME = Instant.parse("2026-09-22T23:30:00Z");
    private static final LocalDate THE_23RD = LocalDate.of(2026, 9, 23);

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ActivityQueryRepository activities;
    @Autowired private GymRecordRepository lifts;

    private UUID athlete;

    @BeforeEach
    void anAthlete() {
        jdbc.update("DELETE FROM users");
        athlete = app.hybrx.ItUsers.insert(jdbc, "night");
    }

    @Test
    @DisplayName("un 5 km corso all'1:30 a Roma è un record del 23, non del 22")
    void aNightRunIsOnTheAthletesDay() {
        jdbc.update("""
                INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type,
                                        duration_s, distance_m)
                VALUES (?, ?, 'STRAVA', ?, ?, 'RUNNING', ?, ?)
                """, UUID.randomUUID(), athlete, UUID.randomUUID().toString(),
                Timestamp.from(HALF_PAST_ONE_IN_ROME), 25 * 60, 5000);

        assertThat(activities.records(athlete, ROME))
                .singleElement()
                .satisfies(record -> assertThat(record.when()).isEqualTo(THE_23RD));
        assertThat(activities.distanceProgress(athlete, ROME))
                .singleElement()
                .satisfies(progress -> assertThat(progress.bestOn()).isEqualTo(THE_23RD));
    }

    @Test
    @DisplayName("un massimale sollevato all'1:30 a Roma è un record del 23")
    void aNightLiftIsOnTheAthletesDay() {
        UUID session = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO workout_sessions (id, user_id, plan_name, started_at, finished_at)
                VALUES (?, ?, 'Notte', ?, ?)
                """, session, athlete, Timestamp.from(HALF_PAST_ONE_IN_ROME),
                Timestamp.from(HALF_PAST_ONE_IN_ROME.plusSeconds(3600)));
        UUID exercise = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO workout_exercise_notes (id, session_id, position, exercise_name)
                VALUES (?, ?, 1, 'Stacco')
                """, exercise, session);
        jdbc.update("""
                INSERT INTO workout_set_logs (id, exercise_note_id, position, reps, weight_kg, completed)
                VALUES (?, ?, 1, '3', 140::numeric, true)
                """, UUID.randomUUID(), exercise);

        assertThat(lifts.bestLifts(athlete, ROME, "Nuovo esercizio"))
                .singleElement()
                .satisfies(record -> assertThat(record.when()).isEqualTo(THE_23RD));
    }
}
