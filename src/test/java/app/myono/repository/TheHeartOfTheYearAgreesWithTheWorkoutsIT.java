package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.repository.TelemetryQueryRepository.HeartSeconds;
import app.myono.service.HeartRateZoneCalculator;

/**
 * The zones of «Il tuo 2026» are the sum of the zones each workout's page shows, on a real PostgreSQL (27/12). Two queries
 * count the same readings, and one which forgot the thirty seconds of a pause, or cut a workout with a higher peak on the
 * profile's maximum, would tell another year.
 */
@SpringBootTest
@RequiresDocker
class TheHeartOfTheYearAgreesWithTheWorkoutsIT extends DatabaseIntegrationTestBase {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final Instant FROM = LocalDate.of(2026, 1, 1).atStartOfDay(ROME).toInstant();
    private static final Instant TO = LocalDate.of(2027, 1, 1).atStartOfDay(ROME).toInstant();
    private static final int PROFILE_MAX = 190;

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TelemetryQueryRepository telemetry;
    @Autowired private HeartRateZoneCalculator zones;

    @Test
    @DisplayName("i secondi in ogni zona sono la somma di quelli dei singoli allenamenti")
    void theYearIsTheSumOfItsWorkouts() {
        UUID athlete = ItUsers.insert(jdbc, "cuore");
        // The profile's zones: 95, 114, 133, 152, 171. A null reading, a pause of six minutes, one under every zone.
        UUID withAPause = workout(athlete, "2026-03-10T08:00:00Z", 180);
        reading(withAPause, athlete, 0, 100);
        reading(withAPause, athlete, 1, 120);
        reading(withAPause, athlete, 5, null);
        reading(withAPause, athlete, 10, 150);
        reading(withAPause, athlete, 400, 172);
        reading(withAPause, athlete, 401, 80);
        // Its own peak moves the zones: 100, 120, 140, 160, 180.
        UUID aboveTheProfile = workout(athlete, "2026-05-10T08:00:00Z", 200);
        reading(aboveTheProfile, athlete, 0, 97);
        reading(aboveTheProfile, athlete, 10, 175);
        reading(aboveTheProfile, athlete, 30, 190);
        // Started at 23:30 on 31 December in Rome, and its readings are of the new year.
        UUID acrossMidnight = workout(athlete, "2026-12-31T22:30:00Z", null);
        reading(acrossMidnight, athlete, 5000, 140);
        reading(acrossMidnight, athlete, 5010, 140);
        notOfThisYear(athlete);
        // The gym is left out: between two sets the heart is slow, however heavy they are.
        UUID gym = workout(athlete, "2026-06-10T08:00:00Z", 180);
        jdbc.update("UPDATE activities SET sport_type = 'STRENGTH' WHERE id = ?", gym);
        reading(gym, athlete, 0, 100);
        UUID stranger = ItUsers.insert(jdbc, "cuore-altrui");
        UUID theirs = workout(stranger, "2026-03-10T08:00:00Z", null);
        reading(theirs, stranger, 0, 140);

        List<HeartSeconds> year = telemetry.heartSecondsBetween(athlete, PROFILE_MAX, FROM, TO);

        Map<UUID, Integer> maxOf = new LinkedHashMap<>();
        maxOf.put(withAPause, PROFILE_MAX);
        maxOf.put(aboveTheProfile, 200);
        maxOf.put(acrossMidnight, PROFILE_MAX);
        double[] ofTheWorkouts = new double[5];
        maxOf.forEach((workout, max) -> {
            int[] seconds = telemetry.secondsPerHeartRateZone(workout, athlete, zones.zoneBounds(max));
            for (int zone = 0; zone < seconds.length; zone++) {
                ofTheWorkouts[zone] += seconds[zone];
            }
        });
        assertThat(byZone(year)).containsExactly(ofTheWorkouts, within(0.001))
                .containsExactly(new double[] {1, 9, 41, 20, 2}, within(0.001));
        assertThat(year.stream().mapToDouble(HeartSeconds::seconds).sum())
                .as("il tempo sotto alla prima zona è nelle ore, non nelle zone").isEqualTo(84, within(0.001));
        assertThat(year).extracting(HeartSeconds::workouts).as("quanti allenamenti racconta").containsOnly(3);
        assertThat(year).extracting(HeartSeconds::maxUsed).containsOnly(PROFILE_MAX, 200);
    }

    @Test
    @DisplayName("un anno senza battito non ha righe, anche con una serie di soli buchi")
    void withoutReadingsThereIsNothing() {
        UUID athlete = ItUsers.insert(jdbc, "senza-cuore");
        UUID pace = workout(athlete, "2026-03-10T08:00:00Z", 180);
        reading(pace, athlete, 0, null);
        notOfThisYear(athlete);

        assertThat(telemetry.heartSecondsBetween(athlete, PROFILE_MAX, FROM, TO)).isEmpty();
    }

    /** One started the year before with readings of this one, and one started right after its end. */
    private void notOfThisYear(UUID athlete) {
        UUID before = workout(athlete, "2025-12-31T22:50:00Z", null);
        reading(before, athlete, 1200, 160);
        UUID after = workout(athlete, "2026-12-31T23:10:00Z", null);
        reading(after, athlete, 0, 160);
    }

    /** In the highest zone whose floor the reading reaches; under the first one, in none. */
    private double[] byZone(List<HeartSeconds> rows) {
        double[] seconds = new double[5];
        for (HeartSeconds row : rows) {
            int[] floors = zones.zoneBounds(row.maxUsed());
            int zone = floors.length - 1;
            while (zone >= 0 && row.hr() < floors[zone]) {
                zone--;
            }
            if (zone >= 0) {
                seconds[zone] += row.seconds();
            }
        }
        return seconds;
    }

    private UUID workout(UUID user, String start, Integer maxHr) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type, duration_s, max_hr)
                VALUES (?, ?, 'FIT_UPLOAD', ?, ?, 'RUNNING', 600, ?)
                """, id, user, id.toString(), Timestamp.from(Instant.parse(start)), maxHr);
        return id;
    }

    private void reading(UUID workout, UUID user, int secondsIn, Integer hr) {
        jdbc.update("""
                INSERT INTO telemetry_samples (time, activity_id, user_id, hr)
                SELECT start_time + make_interval(secs => ?), id, ?, ? FROM activities WHERE id = ?
                """, secondsIn, user, hr, workout);
    }
}
