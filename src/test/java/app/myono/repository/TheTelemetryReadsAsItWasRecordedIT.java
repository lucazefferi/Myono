package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.model.TelemetryMetric;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * La telemetria si rilegge com'era stata registrata, su un PostgreSQL vero.
 *
 * <p><b>Scan S-132.</b> Un battito mancante tornava come zero: {@code wasNull()} guardava la colonna
 * letta prima, e ogni sosta a un semaforo disegnava un crollo a zero.
 *
 * <p><b>Scan S-088.</b> Le zone cardio contavano un secondo per lettura. Un orologio in registrazione
 * intelligente scrive ogni pochi secondi, e un'attività lunga ora tiene al massimo qualche migliaio
 * di letture: una lettura vale il tempo fino alla successiva, fino a trenta secondi.
 */
@SpringBootTest
@RequiresDocker
class TheTelemetryReadsAsItWasRecordedIT extends DatabaseIntegrationTestBase {

    private static final Instant START = Instant.parse("2026-09-24T10:00:00Z");

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TelemetryQueryRepository telemetry;

    private UUID activity(UUID athlete) {
        UUID activity = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type, duration_s)
                VALUES (?, ?, 'FIT_UPLOAD', ?, ?, 'RUNNING', 600)
                """, activity, athlete, activity.toString(), Timestamp.from(START));
        return activity;
    }

    private void reading(UUID activity, UUID athlete, int secondsIn, Integer hr) {
        jdbc.update("INSERT INTO telemetry_samples (time, activity_id, user_id, hr) VALUES (?, ?, ?, ?)",
                Timestamp.from(START.plusSeconds(secondsIn)), activity, athlete, hr);
    }

    @Test
    @DisplayName("un battito mancante torna come null, non come zero")
    void aMissingReadingIsNull() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "buchi");
        UUID activity = activity(athlete);
        reading(activity, athlete, 0, 140);
        reading(activity, athlete, 1, null);
        reading(activity, athlete, 2, 142);

        assertThat(telemetry.readSeries(activity, athlete, TelemetryMetric.HEART_RATE))
                .extracting(TelemetryQueryRepository.Sample::value)
                .containsExactly(140.0, null, 142.0);
    }

    @Test
    @DisplayName("le zone contano il tempo fra le letture, fino a trenta secondi")
    void theZonesCountTimeNotReadings() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "zone");
        UUID activity = activity(athlete);
        for (int second = 0; second < 10; second++) {
            reading(activity, athlete, second, 140);    // 1 Hz: ten seconds
        }
        for (int second = 10; second <= 25; second += 5) {
            reading(activity, athlete, second, 160);    // every 5 s; the last before a long pause
        }
        reading(activity, athlete, 330, 170);           // after a 5-minute pause
        reading(activity, athlete, 331, 230);           // the last one, above any maximum: still zone 3

        int[] seconds = telemetry.secondsPerHeartRateZone(activity, athlete, new int[] {100, 150, 165});

        assertThat(seconds).containsExactly(10, 15 + TelemetryQueryRepository.MOST_SECONDS_PER_READING, 2);
    }

    /**
     * The heart rates of the home's card in one read (13/12): only readings, each workout's seconds from its own first
     * reading, nothing of a workout that is not the athlete's.
     */
    @Test
    @DisplayName("il battito di più allenamenti in una lettura: solo le letture, i secondi di ognuno, niente d'altri")
    void theHeartRatesOfTheCardInOneRead() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "anteprima");
        UUID first = activity(athlete);
        UUID second = activity(athlete);
        reading(first, athlete, 0, null);
        reading(first, athlete, 10, 120);
        reading(first, athlete, 70, 140);
        reading(second, athlete, 0, 100);
        UUID stranger = app.myono.ItUsers.insert(jdbc, "estraneo");
        UUID theirs = activity(stranger);
        reading(theirs, stranger, 0, 150);

        var read = telemetry.heartRatesOf(athlete, java.util.List.of(first, second, theirs));

        assertThat(read).containsOnlyKeys(first, second);
        assertThat(read.get(first)).containsExactly(new TelemetryQueryRepository.Sample(0, 120.0),
                new TelemetryQueryRepository.Sample(60, 140.0));
        assertThat(read.get(second)).containsExactly(new TelemetryQueryRepository.Sample(0, 100.0));
    }
}
