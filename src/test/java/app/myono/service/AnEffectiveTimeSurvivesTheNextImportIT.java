package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.dto.NewActivity;
import app.myono.model.Activity;
import app.myono.repository.ActivityRepository;
import app.myono.repository.ActivitySourceRepository;
import app.myono.service.ActivityService.WriteDisposition;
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
 * CONFLICT DO UPDATE), e una fonte esterna rimanda le attività. Una correzione scritta sul tempo del fornitore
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
        athlete = app.myono.ItUsers.insert(jdbc, "effettivo");
    }

    private static NewActivity theRepeats(int moving) {
        return new NewActivity(Instant.parse("2026-09-25T06:00:00Z"), "RUNNING", 2183, moving, 6000.0,
                160, 182, moving / 6.0, null, null, null, null, 450, 41.3, "watch-123", "WATCH");
    }

    @Test
    @DisplayName("the same workout sent again, even with a new moving time, leaves the correction")
    void theCorrectionSurvives() {
        UUID id = service.createWithResult(athlete, theRepeats(1739), "Ripetute").activityId();
        assertThat(service.setEffectiveTime(athlete, id, 1500)).isEqualTo(ActivityService.TimeCorrection.SAVED);

        assertThat(service.createWithResult(athlete, theRepeats(1739), "Ripetute").disposition())
                .isEqualTo(WriteDisposition.REPLAYED);
        // The watch's resend updates its own observation, both times included.
        sources.record(athlete, id, theRepeats(1745));

        Activity stored = activities.findByIdAndUserId(id, athlete).orElseThrow();
        assertThat(stored.getEffectiveTimeSeconds()).isEqualTo(1500);
        assertThat(stored.getWorkSeconds()).isEqualTo(1500);
        assertThat(stored.getAvgPaceSecondsPerKm()).isEqualByComparingTo("250.0");
        assertThat(stored.getCalories()).isEqualTo(450);
    }
}
