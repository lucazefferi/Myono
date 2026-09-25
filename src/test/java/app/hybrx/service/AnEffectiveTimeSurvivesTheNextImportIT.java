package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.RequiresDocker;
import app.hybrx.dto.NewActivity;
import app.hybrx.model.Activity;
import app.hybrx.repository.ActivityRepository;
import app.hybrx.repository.ActivitySourceRepository;
import app.hybrx.service.ActivityService.WriteDisposition;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Il tempo effettivo sopravvive a un nuovo invio dello stesso allenamento, sul database vero.
 *
 * <p>Per questo è una colonna sua e non una riscrittura di {@code moving_time_s}: l'import aggiorna
 * i due tempi dell'osservazione a ogni nuovo invio ({@code ActivitySourceRepository.record}, ON
 * CONFLICT DO UPDATE), e Strava rimanda le attività. Una correzione scritta sul tempo del fornitore
 * sparirebbe al primo rinvio.
 */
@SpringBootTest
@RequiresDocker
class AnEffectiveTimeSurvivesTheNextImportIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ActivityService service;
    @Autowired private ActivityRepository activities;
    @Autowired private ActivitySourceRepository sources;

    private UUID athlete;

    @BeforeEach
    void anAthlete() {
        jdbc.update("DELETE FROM users");
        athlete = app.hybrx.ItUsers.insert(jdbc, "effettivo");
    }

    private static NewActivity theRepeats(int moving) {
        return new NewActivity(Instant.parse("2026-09-25T06:00:00Z"), "RUNNING", 2183, moving, 6000.0,
                160, 182, moving / 6.0, null, null, null, null, 450, 41.3, "strava-123", "STRAVA");
    }

    @Test
    @DisplayName("the same workout sent again, even with a new moving time, leaves the correction")
    void theCorrectionSurvives() {
        UUID id = service.createWithResult(athlete, theRepeats(1739), "Ripetute").activityId();
        assertThat(service.setEffectiveTime(athlete, id, 1500)).isEqualTo(ActivityService.TimeCorrection.SAVED);

        assertThat(service.createWithResult(athlete, theRepeats(1739), "Ripetute").disposition())
                .isEqualTo(WriteDisposition.REPLAYED);
        // Strava's resend updates its own observation, both times included.
        sources.record(athlete, id, theRepeats(1745));

        Activity stored = activities.findByIdAndUserId(id, athlete).orElseThrow();
        assertThat(stored.getEffectiveTimeSeconds()).isEqualTo(1500);
        assertThat(stored.getWorkSeconds()).isEqualTo(1500);
        assertThat(stored.getAvgPaceSecondsPerKm()).isEqualByComparingTo("250.0");
        assertThat(stored.getCalories()).isEqualTo(450);
    }
}
