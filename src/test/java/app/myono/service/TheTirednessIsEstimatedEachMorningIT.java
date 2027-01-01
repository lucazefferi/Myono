package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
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
import app.myono.repository.EffortRepository;
import app.myono.repository.HealthStepsRepository;

/** {@link FatigueEstimate} on PostgreSQL: months of workouts and not the last fifty, and only one's own. */
@SpringBootTest
@RequiresDocker
class TheTirednessIsEstimatedEachMorningIT extends DatabaseIntegrationTestBase {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate TODAY = LocalDate.now(ROME);

    @Autowired private JdbcTemplate jdbc;
    @Autowired private FatigueEstimate tiredness;
    @Autowired private EffortRepository efforts;
    @Autowired private HealthStepsRepository steps;

    private void hardHour(UUID athlete, LocalDate day) {
        jdbc.update("""
                INSERT INTO activities (id, user_id, source, start_time, sport_type, duration_s, effort)
                VALUES (?, ?, 'MANUAL', ?, 'RUNNING', 3600, 7)
                """, UUID.randomUUID(), athlete, Timestamp.from(day.atTime(18, 0).atZone(ROME).toInstant()));
    }

    private void walked(UUID athlete, String provider, LocalDate day, int count, int minutesAgo) {
        jdbc.update("""
                INSERT INTO health_daily_steps (user_id, provider, day, time_zone, steps, observed_at)
                VALUES (?, ?, ?, 'Europe/Rome', ?, now() - make_interval(mins => ?))
                """, athlete, provider, day, count, minutesAgo);
    }

    @Test
    @DisplayName("novanta giorni di allenamenti danno una stima ogni mattina, e quelli di un altro non contano")
    void monthsOfWorkouts() {
        UUID athlete = ItUsers.pro(jdbc, "tired-every-day");
        UUID other = ItUsers.pro(jdbc, "never-trains");
        for (int back = 1; back <= 96; back++) {
            hardHour(athlete, TODAY.minusDays(back));
        }

        var tired = tiredness.tenths(athlete, TODAY.minusDays(89), TODAY.minusDays(1), List.of());

        assertThat(tired).hasSize(89);
        assertThat(tired.values()).as("un'ora dura ogni sera").allMatch(one -> one > 20);
        assertThat(efforts.recentSince(athlete, TODAY.minusDays(100).atStartOfDay(ROME).toInstant())).hasSize(50);
        assertThat(tiredness.tenths(other, TODAY.minusDays(89), TODAY, List.of())).isEmpty();
    }

    @Test
    @DisplayName("dei passi di un giorno vale l'ultima lettura, solo la propria")
    void theStepsOfEachDay() {
        UUID athlete = ItUsers.pro(jdbc, "walks");
        UUID other = ItUsers.pro(jdbc, "walks-too");
        walked(athlete, "HEALTHKIT", TODAY.minusDays(1), 4_000, 60);
        walked(athlete, "HEALTH_CONNECT", TODAY.minusDays(1), 9_000, 5);
        walked(other, "HEALTHKIT", TODAY.minusDays(2), 20_000, 5);

        assertThat(steps.between(athlete, TODAY.minusDays(28), TODAY)).containsOnly(java.util.Map.entry(TODAY.minusDays(1), 9_000));
    }
}
