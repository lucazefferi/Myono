package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.dto.SleepAverage;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Le due cancellazioni a fette e la media del sonno, sul database vero (S-188).
 *
 * <p>Tre query nuove che un mock non esegue: due {@code DELETE} per {@code ctid} a fette, e una media
 * che prende una notte sola per giorno quando due telefoni hanno letto la stessa notte - altrimenti
 * chi ha due fonti ha la media di una notte contata due volte.
 */
@SpringBootTest
@RequiresDocker
class StepsAndSleepOlderThanAYearGoIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private HealthStepsRepository steps;
    @Autowired private HealthSleepRepository sleep;

    private final LocalDate today = LocalDate.of(2026, 9, 25);
    private final LocalDate aYearAgo = today.minusMonths(12);
    private UUID athlete;

    @BeforeEach
    void anAthlete() {
        jdbc.update("DELETE FROM users");
        athlete = app.myono.ItUsers.insert(jdbc, "dodici");
    }

    private void night(LocalDate day, String provider, int minutes, Instant observed) {
        jdbc.update("""
                INSERT INTO health_sleep_nights (user_id, provider, day, time_zone, minutes_asleep, observed_at)
                VALUES (?, ?, ?, 'Europe/Rome', ?, ?)
                """, athlete, provider, day, minutes, Timestamp.from(observed));
    }

    private void steps(LocalDate day) {
        jdbc.update("""
                INSERT INTO health_daily_steps (user_id, provider, day, time_zone, steps, observed_at)
                VALUES (?, 'HEALTHKIT', ?, 'Europe/Rome', 8000, now())
                """, athlete, day);
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }

    @Test
    @DisplayName("rows older than the cutoff go, in slices; the rest stay")
    void theOldOnesGoInSlices() {
        for (int back = 0; back < 5; back++) {
            steps(aYearAgo.minusDays(1 + back));
            night(aYearAgo.minusDays(1 + back), "HEALTHKIT", 400, Instant.now());
        }
        steps(aYearAgo);
        night(aYearAgo, "HEALTHKIT", 400, Instant.now());

        assertThat(steps.deleteBefore(aYearAgo, 3)).isEqualTo(3);
        assertThat(steps.deleteBefore(aYearAgo, 3)).isEqualTo(2);
        assertThat(sleep.deleteBefore(aYearAgo, 10)).isEqualTo(5);

        assertThat(count("health_daily_steps")).isEqualTo(1);
        assertThat(count("health_sleep_nights")).isEqualTo(1);
    }

    @Test
    @DisplayName("the average takes one reading per night, the latest, and only inside the year")
    void theAverageCountsEachNightOnce() {
        Instant earlier = Instant.parse("2026-09-20T08:00:00Z");
        Instant later = Instant.parse("2026-09-21T08:00:00Z");
        night(today.minusDays(1), "HEALTHKIT", 300, earlier);
        night(today.minusDays(1), "HEALTH_CONNECT", 420, later);
        night(today.minusDays(2), "HEALTHKIT", 480, earlier);
        night(aYearAgo.minusDays(1), "HEALTHKIT", 60, earlier);

        assertThat(sleep.averageSince(athlete, aYearAgo)).contains(new SleepAverage(450, 2));
        assertThat(sleep.averageSince(UUID.randomUUID(), aYearAgo)).isEmpty();
    }

    /**
     * Le notti di un intervallo per il grafico del check-up (22/11): una per giorno, la piu' recente quando due telefoni
     * hanno letto la stessa notte, solo dell'atleta e solo dentro all'intervallo.
     */
    @Test
    @DisplayName("the nights of a range: one a day, the latest reading, only this athlete's")
    void theNightsOfARange() {
        UUID other = app.myono.ItUsers.insert(jdbc, "altro");
        night(today.minusDays(10), "HEALTHKIT", 400, Instant.parse("2026-09-15T06:00:00Z"));
        night(today.minusDays(2), "HEALTHKIT", 380, Instant.parse("2026-09-23T06:00:00Z"));
        night(today.minusDays(2), "HEALTH_CONNECT", 430, Instant.parse("2026-09-23T07:00:00Z"));
        night(today, "HEALTHKIT", 450, Instant.parse("2026-09-25T06:00:00Z"));
        jdbc.update("""
                INSERT INTO health_sleep_nights (user_id, provider, day, time_zone, minutes_asleep, observed_at)
                VALUES (?, 'HEALTHKIT', ?, 'Europe/Rome', 300, now())
                """, other, today.minusDays(1));

        var nights = sleep.nightsBetween(athlete, today.minusDays(6), today);

        assertThat(nights).extracting(app.myono.dto.HealthSleepView::date)
                .containsExactly(today.minusDays(2), today);
        assertThat(nights.get(0).minutes()).as("la lettura piu' recente della stessa notte").isEqualTo(430);
    }
}
