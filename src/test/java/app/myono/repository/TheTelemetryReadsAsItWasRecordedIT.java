package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.HeartSlices;
import app.myono.dto.HeartPreview;
import app.myono.dto.HeartPreview.Slice;
import app.myono.model.TelemetryMetric;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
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

        var read = telemetry.heartSlicesOf(athlete, java.util.List.of(first, second, theirs));

        assertThat(read).containsOnlyKeys(first, second);
        assertThat(read.get(first)).containsExactly(new Slice(1, 0, 120), new Slice(1, 60, 140));
        assertThat(read.get(second)).containsExactly(new Slice(1, 0, 100));
    }

    /**
     * The database averages the slices since 25/12, and the line is the one Java drew from every reading: irregular readings
     * with gaps and fractions of a second, readings all in one second, and two readings only.
     */
    @Test
    @DisplayName("la linea del battito contata dal database è quella che Java contava da tutte le letture")
    void theLineIsTheSame() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "stessa-linea");
        Random random = new Random(25);
        Map<UUID, List<Slice>> expected = new HashMap<>();
        for (int workout = 0; workout < 12; workout++) {
            UUID activity = activity(athlete);
            List<Long> millis = new ArrayList<>();
            List<Double> bpm = new ArrayList<>();
            int readings = workout == 0 ? 2 : workout == 1 ? 5 : 40 + random.nextInt(400);
            long at = random.nextInt(5_000);
            for (int i = 0; i < readings; i++) {
                int hr = 80 + random.nextInt(110);
                jdbc.update("INSERT INTO telemetry_samples (time, activity_id, user_id, hr) VALUES (?, ?, ?, ?)",
                        Timestamp.from(START.plusMillis(at)), activity, athlete, hr);
                millis.add(at);
                bpm.add((double) hr);
                at += workout == 1 ? 50 : random.nextInt(40) == 0 ? 600_000 : 700 + random.nextInt(9_000);
            }
            // As the statement rounds them: to the nearest second, halves away from zero.
            List<Integer> offsets = millis.stream().map(m -> (int) Math.round((m - millis.getFirst()) / 1000.0)).toList();
            expected.put(activity, HeartSlices.of(offsets, bpm));
        }

        Map<UUID, List<Slice>> read = telemetry.heartSlicesOf(athlete, expected.keySet());

        assertThat(read).containsOnlyKeys(expected.keySet());
        expected.forEach((activity, slices) -> {
            assertThat(read.get(activity)).usingRecursiveComparison().withComparatorForType(
                    (a, b) -> Math.abs(a - b) < 1e-9 ? 0 : Double.compare(a, b), Double.class).isEqualTo(slices);
            assertThat(HeartPreview.of(read.get(activity))).isEqualTo(HeartPreview.of(slices));
        });
        assertThat(read.values()).as("two readings, and five in one second, are not a line")
                .filteredOn(slices -> HeartPreview.of(slices) == null).hasSize(2);
    }
}
