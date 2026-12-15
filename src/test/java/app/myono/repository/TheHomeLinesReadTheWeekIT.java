package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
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
import app.myono.repository.PhoneHistoryRepository.FigureDay;

/**
 * <b>The new Bento's small lines read the last week of four figures in one query (15/12)</b>: each day once (the latest
 * reading), only the athlete's, inside the window, and a day of half calories out of the calories.
 */
@SpringBootTest
@RequiresDocker
class TheHomeLinesReadTheWeekIT extends DatabaseIntegrationTestBase {

    private static final LocalDate SINCE = LocalDate.parse("2026-12-09");
    private static final LocalDate UNTIL = LocalDate.parse("2026-12-16");

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PhoneHistoryRepository history;

    private void day(UUID athlete, String provider, String day, int steps, Integer active, Integer basal, String observed) {
        jdbc.update("""
                INSERT INTO health_daily_steps
                    (user_id, provider, day, time_zone, steps, active_kcal, basal_kcal, observed_at)
                VALUES (?, ?, ?, 'Europe/Rome', ?, ?, ?, ?)""",
                athlete, provider, LocalDate.parse(day), steps, active, basal, Timestamp.from(Instant.parse(observed)));
    }

    private void night(UUID athlete, String day, int minutes) {
        jdbc.update("""
                INSERT INTO health_sleep_nights (user_id, provider, day, time_zone, minutes_asleep, observed_at)
                VALUES (?, 'HEALTHKIT', ?, 'Europe/Rome', ?, ?)""",
                athlete, LocalDate.parse(day), minutes, Timestamp.from(Instant.parse("2026-12-15T08:00:00Z")));
    }

    private void heart(UUID athlete, String day, int hrv) {
        jdbc.update("""
                INSERT INTO health_heart_days (user_id, provider, day, time_zone, resting_bpm, hrv_ms, observed_at)
                VALUES (?, 'HEALTHKIT', ?, 'Europe/Rome', NULL, ?, ?)""",
                athlete, LocalDate.parse(day), hrv, Timestamp.from(Instant.parse("2026-12-15T08:00:00Z")));
    }

    private static List<String> of(List<FigureDay> days, String figure) {
        return days.stream().filter(d -> d.figure().equals(figure))
                .map(d -> d.day() + "=" + d.value().stripTrailingZeros().toPlainString()).sorted().toList();
    }

    @Test
    @DisplayName("four figures, each day once with the latest reading, only the athlete's and inside the week")
    void theWeek() {
        UUID athlete = ItUsers.insert(jdbc, "righe-home");
        UUID other = ItUsers.insert(jdbc, "righe-home-altro");
        day(athlete, "HEALTH_CONNECT", "2026-12-10", 4000, 300, 1800, "2026-12-10T20:00:00Z");
        day(athlete, "HEALTHKIT", "2026-12-10", 6000, 400, 1800, "2026-12-10T22:00:00Z");
        day(athlete, "HEALTHKIT", "2026-12-12", 8000, null, 1800, "2026-12-12T22:00:00Z");
        day(athlete, "HEALTHKIT", "2026-12-01", 9999, 100, 1800, "2026-12-01T22:00:00Z");
        day(other, "HEALTHKIT", "2026-12-11", 77777, 100, 1800, "2026-12-11T22:00:00Z");
        night(athlete, "2026-12-11", 420);
        heart(athlete, "2026-12-14", 62);

        List<FigureDay> week = history.lastWeek(athlete, SINCE, UNTIL);
        assertThat(of(week, "passi")).containsExactly("2026-12-10=6000", "2026-12-12=8000");
        assertThat(of(week, "calorie")).as("the 12th has no active calories").containsExactly("2026-12-10=2200");
        assertThat(of(week, "sonno")).containsExactly("2026-12-11=420");
        assertThat(of(week, "hrv")).containsExactly("2026-12-14=62");
    }
}
