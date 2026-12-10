package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.dto.HealthHeartUpload;
import app.myono.dto.HealthSleepUpload;
import app.myono.dto.HealthStepsUpload;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * A read that brings the same figures does not rewrite the day (10/12, the sync under load): every opening of the app sent the
 * last seven days again, and each row was rewritten with only a newer read time. The row's {@code xmin} says whether
 * PostgreSQL wrote it.
 */
@SpringBootTest
@RequiresDocker
class AnUnchangedDayIsNotWrittenAgainIT extends DatabaseIntegrationTestBase {

    private static final LocalDate DAY = LocalDate.parse("2026-12-08");
    private static final Instant FIRST = Instant.parse("2026-12-08T20:00:00Z");

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private HealthStepsRepository steps;
    @Autowired
    private HealthSleepRepository sleep;
    @Autowired
    private HealthHeartRepository heart;

    private String version(String table, UUID athlete) {
        return jdbc.queryForObject("SELECT xmin::text FROM " + table + " WHERE user_id = ? AND day = ?", String.class,
                athlete, DAY);
    }

    @Test
    @DisplayName("i passi uguali non riscrivono il giorno, quelli cambiati sì")
    void sameStepsAreNotRewritten() {
        UUID athlete = ItUsers.insert(jdbc, "passi-uguali");
        steps.save(athlete, "HEALTHKIT", "Europe/Rome", FIRST, List.of(new HealthStepsUpload.Day(DAY, 8000, 400, 1700)));
        String before = version("health_daily_steps", athlete);

        steps.save(athlete, "HEALTHKIT", "Europe/Rome", FIRST.plusSeconds(60),
                List.of(new HealthStepsUpload.Day(DAY, 8000, null, null)));
        assertThat(version("health_daily_steps", athlete)).as("same steps, calories not sent").isEqualTo(before);

        steps.save(athlete, "HEALTHKIT", "Europe/Rome", FIRST.plusSeconds(120),
                List.of(new HealthStepsUpload.Day(DAY, 8100, 400, 1700)));
        assertThat(version("health_daily_steps", athlete)).isNotEqualTo(before);
        assertThat(jdbc.queryForObject("SELECT steps FROM health_daily_steps WHERE user_id = ?", Integer.class, athlete))
                .isEqualTo(8100);
    }

    @Test
    @DisplayName("il sonno e il battito uguali non riscrivono il giorno, cambiati sì")
    void sameSleepAndHeartAreNotRewritten() {
        UUID athlete = ItUsers.insert(jdbc, "sonno-uguale");
        sleep.save(athlete, "HEALTHKIT", "Europe/Rome", FIRST, List.of(new HealthSleepUpload.Night(DAY, 420)));
        heart.save(athlete, "HEALTHKIT", "Europe/Rome", FIRST, List.of(new HealthHeartUpload.Day(DAY, 54, 48)));
        String night = version("health_sleep_nights", athlete);
        String beat = version("health_heart_days", athlete);

        sleep.save(athlete, "HEALTHKIT", "Europe/Rome", FIRST.plusSeconds(60), List.of(new HealthSleepUpload.Night(DAY, 420)));
        heart.save(athlete, "HEALTHKIT", "Europe/Rome", FIRST.plusSeconds(60),
                List.of(new HealthHeartUpload.Day(DAY, 54, null)));
        assertThat(version("health_sleep_nights", athlete)).isEqualTo(night);
        assertThat(version("health_heart_days", athlete)).isEqualTo(beat);

        sleep.save(athlete, "HEALTHKIT", "Europe/Rome", FIRST.plusSeconds(120), List.of(new HealthSleepUpload.Night(DAY, 430)));
        heart.save(athlete, "HEALTHKIT", "Europe/Rome", FIRST.plusSeconds(120),
                List.of(new HealthHeartUpload.Day(DAY, 54, 50)));
        assertThat(version("health_sleep_nights", athlete)).isNotEqualTo(night);
        assertThat(version("health_heart_days", athlete)).isNotEqualTo(beat);
    }
}
