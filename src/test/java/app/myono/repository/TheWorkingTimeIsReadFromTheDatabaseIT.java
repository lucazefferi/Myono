package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.dto.ActivityFilter;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Ogni query che mostra un tempo di lavoro legge quello in movimento, sul database vero.
 *
 * <p>Davide, 25/09: «ho stoppato il timer nei riposi tra ripetute. Garmin legge effettivi 28 min ma
 * app prende il tempo totale». La ripetuta qui è la sua: 6 km, 36:23 trascorsi, 28:59 in movimento.
 * La card da condividere, l'elenco dei recenti che alimenta home e prompt, lo storico, la falcata, e
 * i record per distanza leggevano {@code duration_s}; leggono {@code ActivityTime.SQL} o {@code ActivityTime.SQL_A}.
 */
@SpringBootTest
@RequiresDocker
class TheWorkingTimeIsReadFromTheDatabaseIT extends DatabaseIntegrationTestBase {

    private static final int ELAPSED = 2183;
    private static final int MOVING = 1739;

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ActivityQueryRepository activities;
    @Autowired private StoryFactsRepository story;
    @Autowired private TrainingHistoryRepository history;

    private UUID athlete;

    @BeforeEach
    void anAthlete() {
        jdbc.update("DELETE FROM users");
        athlete = app.myono.ItUsers.insert(jdbc, "ripetute");
    }

    private UUID run(Instant when, double metres, int elapsed, Integer moving) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type,
                                        duration_s, moving_time_s, distance_m, avg_pace_s_km, avg_cadence)
                VALUES (?, ?, 'STRAVA', ?, ?, 'RUNNING', ?, ?, ?, 289.8, 172)
                """, id, athlete, id.toString(), Timestamp.from(when), elapsed, moving, metres);
        return id;
    }

    @Test
    @DisplayName("the share card, the recent list, the history and the stride read the moving time")
    void theRepeatsShowTheirMovingTime() {
        UUID repeats = run(Instant.parse("2026-09-25T06:00:00Z"), 6000, ELAPSED, MOVING);

        assertThat(story.find(repeats, athlete).orElseThrow().durationSeconds()).isEqualTo(MOVING);
        assertThat(activities.findNewest(athlete, ActivityFilter.none(), 5).get(0).durationSeconds())
                .isEqualTo(MOVING);
        assertThat(history.findPage(athlete, 5, 0).get(0).durationMin()).isEqualTo(MOVING / 60);
        assertThat(activities.recentRunningForm(athlete, 5).get(0).durationSeconds()).isEqualTo(MOVING);
    }

    @Test
    @DisplayName("and without a moving time, the elapsed one")
    void withoutAMovingTimeTheElapsedOne() {
        UUID manual = run(Instant.parse("2026-09-25T06:00:00Z"), 6000, ELAPSED, null);

        assertThat(story.find(manual, athlete).orElseThrow().durationSeconds()).isEqualTo(ELAPSED);
    }

    /**
     * A 5 km with the timer stopped at a crossing is faster than its elapsed time says: the records
     * rank by the same time the pace is computed from.
     */
    @Test
    @DisplayName("the records per distance rank by the moving time too")
    void theRecordsRankByTheMovingTime() {
        UUID pausedButFaster = run(Instant.parse("2026-09-20T06:00:00Z"), 5000, 1500, 1300);
        run(Instant.parse("2026-09-22T06:00:00Z"), 5000, 1400, 1400);

        assertThat(activities.personalBests(athlete)).containsOnlyKeys(pausedButFaster);
        assertThat(activities.distanceProgress(athlete, ZoneId.of("Europe/Rome")))
                .filteredOn(progress -> "5k".equals(progress.bucket()))
                .singleElement()
                .satisfies(progress -> assertThat(progress.bestSeconds()).isEqualTo(1300));
    }

    /** The athlete's own time wins over both, in every query, by the same rule. */
    @Test
    @DisplayName("a effective time, written by the athlete, wins over the moving one")
    void theEffectiveTimeWins() {
        UUID repeats = run(Instant.parse("2026-09-25T06:00:00Z"), 6000, ELAPSED, MOVING);
        jdbc.update("UPDATE activities SET effective_time_s = 1500 WHERE id = ?", repeats);

        assertThat(story.find(repeats, athlete).orElseThrow().durationSeconds()).isEqualTo(1500);
        assertThat(activities.findNewest(athlete, ActivityFilter.none(), 5).get(0).durationSeconds())
                .isEqualTo(1500);
    }
}
