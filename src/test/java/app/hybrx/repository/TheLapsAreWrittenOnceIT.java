package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.RequiresDocker;
import app.hybrx.dto.ActivityLap;
import app.hybrx.dto.NewActivity;
import app.hybrx.service.ActivityService;

/**
 * I lap sul database vero: la migrazione, una serie sola per allenamento, l'atleta nella query, e
 * via con l'attività.
 *
 * <p>SQL nuovo (V120, {@link ActivityLapRepository}), e una query provata solo contro un mock non è
 * provata.
 */
@SpringBootTest
@RequiresDocker
class TheLapsAreWrittenOnceIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ActivityService service;
    @Autowired private ActivityLapRepository laps;

    private UUID athlete;
    private UUID other;
    private UUID workout;

    @BeforeEach
    void aRun() {
        jdbc.update("DELETE FROM users");
        athlete = app.hybrx.ItUsers.insert(jdbc, "lap");
        other = app.hybrx.ItUsers.insert(jdbc, "altro");
        Instant start = Instant.now().minus(2, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS);
        workout = service.createWithResult(athlete, new NewActivity(start, "RUNNING", 628, 628,
                2007.5, 150, 170, 313.0, null, null, null, null, 150, 20.0, "lap-1", "FIT_UPLOAD"),
                null).activityId();
    }

    @Test
    @DisplayName("scritti una volta, letti in ordine coi decimi; una seconda fonte non scrive sopra")
    void writtenOnce() {
        int first = laps.writeIfNone(athlete, workout, "FIT_UPLOAD", List.of(new ActivityLap(1, 317.7, 1000.0),
                new ActivityLap(2, 309.8, 1000.0), new ActivityLap(3, 1.5, 7.5)));
        int second = laps.writeIfNone(athlete, workout, "FIT_UPLOAD", List.of(new ActivityLap(1, 318, 1000.0)));

        assertThat(first).isEqualTo(3);
        assertThat(second).isZero();
        assertThat(laps.find(workout, athlete)).containsExactly(new ActivityLap(1, 317.7, 1000.0),
                new ActivityLap(2, 309.8, 1000.0), new ActivityLap(3, 1.5, 7.5));
        assertThat(laps.hasLaps(workout, athlete)).isTrue();
    }

    @Test
    @DisplayName("un altro atleta non li legge; cancellata l'attività, i lap vanno con lei")
    void ownedAndCascaded() {
        laps.writeIfNone(athlete, workout, "FIT_UPLOAD", List.of(new ActivityLap(1, 317.7, 1000.0)));

        assertThat(laps.find(workout, other)).isEmpty();
        assertThat(laps.hasLaps(workout, other)).isFalse();

        jdbc.update("DELETE FROM activities WHERE id = ?", workout);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM activity_laps WHERE activity_id = ?",
                Integer.class, workout)).isZero();
    }

    /**
     * I lap di più allenamenti in una query sola, per il coach (25/09): per allenamento e in ordine, e
     * l'atleta nella query - quelli di un altro non escono nemmeno chiedendo il suo id.
     */
    @Test
    @DisplayName("i lap di più allenamenti in una query, solo dell'atleta")
    void severalAtOnceAndOnlyHis() {
        Instant start = Instant.now().minus(1, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS);
        UUID his = service.createWithResult(other, new NewActivity(start, "RUNNING", 600, 600, 2000.0,
                null, null, 300.0, null, null, null, null, null, null, "lap-other", "FIT_UPLOAD"), null)
                .activityId();
        laps.writeIfNone(athlete, workout, "FIT_UPLOAD", List.of(new ActivityLap(1, 317.7, 1000.0),
                new ActivityLap(2, 309.8, 1000.0)));
        laps.writeIfNone(other, his, "FIT_UPLOAD", List.of(new ActivityLap(1, 300, 1000.0),
                new ActivityLap(2, 300, 1000.0)));

        var mine = laps.findAll(athlete, List.of(workout, his));

        assertThat(mine).containsOnlyKeys(workout);
        assertThat(mine.get(workout)).containsExactly(new ActivityLap(1, 317.7, 1000.0),
                new ActivityLap(2, 309.8, 1000.0));
        assertThat(laps.findAll(athlete, List.of())).isEmpty();
    }
}
