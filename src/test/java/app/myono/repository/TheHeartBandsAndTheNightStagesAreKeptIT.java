package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.dto.HealthHeartUpload;
import app.myono.dto.HealthSleepUpload;
import app.myono.dto.PhoneShapesText;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The heart rate's two-hour bands and the night's stages (V292, 15/12): written in the text the table checks, kept when a later
 * read does not carry them, and read back for the home's last twenty-four hours and the latest night.
 */
@SpringBootTest
@RequiresDocker
class TheHeartBandsAndTheNightStagesAreKeptIT extends DatabaseIntegrationTestBase {

    private static final LocalDate TODAY = LocalDate.parse("2026-12-15");
    private static final Instant FIRST = Instant.parse("2026-12-15T19:00:00Z");

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private HealthHeartRepository heart;
    @Autowired
    private HealthSleepRepository sleep;

    private static List<HealthHeartUpload.Band> twelve(int slot, int min, int max) {
        List<HealthHeartUpload.Band> slots = new ArrayList<>(Collections.nCopies(HealthHeartUpload.SLOTS, null));
        slots.set(slot, new HealthHeartUpload.Band(min, max));
        return slots;
    }

    @Test
    @DisplayName("the bands of yesterday and today read back, and a later read without them does not erase them")
    void theBandsAreKept() {
        UUID athlete = ItUsers.insert(jdbc, "battito-fasce");
        heart.save(athlete, "HEALTHKIT", "Europe/Rome", FIRST, List.of(
                new HealthHeartUpload.Day(TODAY.minusDays(1), 52, null, twelve(11, 48, 70)),
                new HealthHeartUpload.Day(TODAY, 51, null, twelve(0, 47, 55))));
        heart.save(athlete, "HEALTHKIT", "Europe/Rome", FIRST.plusSeconds(600),
                List.of(new HealthHeartUpload.Day(TODAY, 50, null)));

        var days = heart.bandsFrom(athlete, TODAY.minusDays(1)).orElseThrow();
        assertThat(days.provider()).isEqualTo("HEALTHKIT");
        assertThat(days.yesterday()).hasSize(12).element(11).isEqualTo(new PhoneShapesText.Band(48, 70));
        assertThat(days.today()).hasSize(12).element(0).isEqualTo(new PhoneShapesText.Band(47, 55));
        assertThat(days.resting()).isEqualTo(50);
        assertThat(heart.bandsFrom(ItUsers.insert(jdbc, "battito-niente"), TODAY.minusDays(1))).isEmpty();
    }

    @Test
    @DisplayName("the latest night with stages reads back in order, and the stages stay when a later read has only minutes")
    void theStagesAreKept() {
        UUID athlete = ItUsers.insert(jdbc, "sonno-fasi");
        List<HealthSleepUpload.Stage> stages = List.of(new HealthSleepUpload.Stage("CORE", 315, 340),
                new HealthSleepUpload.Stage("DEEP", 340, 385), new HealthSleepUpload.Stage("REM", 385, 410));
        sleep.save(athlete, "HEALTH_CONNECT", "Europe/Rome", FIRST,
                List.of(new HealthSleepUpload.Night(TODAY, 95, stages)));
        sleep.save(athlete, "HEALTH_CONNECT", "Europe/Rome", FIRST.plusSeconds(600),
                List.of(new HealthSleepUpload.Night(TODAY, 96)));

        var night = sleep.latestStages(athlete).orElseThrow();
        assertThat(night.day()).isEqualTo(TODAY);
        assertThat(night.stages()).containsExactly(new PhoneShapesText.Stage("CORE", 315, 340),
                new PhoneShapesText.Stage("DEEP", 340, 385), new PhoneShapesText.Stage("REM", 385, 410));
        assertThat(jdbc.queryForObject("SELECT minutes_asleep FROM health_sleep_nights WHERE user_id = ?", Integer.class,
                athlete)).isEqualTo(96);
    }

    @Test
    @DisplayName("the table refuses bands and stages of another shape, and a day of bands alone is a day")
    void theTableHoldsTheShape() {
        UUID athlete = ItUsers.insert(jdbc, "forme-vincoli");
        for (String bands : List.of("'47-62'", "'4-62,,,,,,,,,,,'", "'47-62;,,,,,,,,,,'")) {
            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO health_heart_days (user_id, provider, day, time_zone, bands, observed_at)
                    VALUES (?, 'HEALTHKIT', DATE '2026-12-15', 'Europe/Rome', %s, now())""".formatted(bands), athlete))
                    .as(bands).isInstanceOf(DataIntegrityViolationException.class);
        }
        jdbc.update("""
                INSERT INTO health_heart_days (user_id, provider, day, time_zone, bands, observed_at)
                VALUES (?, 'HEALTHKIT', DATE '2026-12-15', 'Europe/Rome', ',47-62,,,,,,,,,,', now())""", athlete);
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO health_sleep_nights (user_id, provider, day, time_zone, minutes_asleep, stages, observed_at)
                VALUES (?, 'HEALTHKIT', DATE '2026-12-15', 'Europe/Rome', 90, 'X10-20', now())""", athlete))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
