package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.dto.ParsedSample;
import app.myono.config.CacheConfig;

/**
 * «Elimina i dati importati» takes everything imported, and the phone's heart rate also out of the workouts Myono saw.
 *
 * <p>Found by the security audit of 25/12: a workout seen by the phone and by Myono stayed, as it should, and its series
 * stayed with it, so the feed and the coach went on reading a heart rate whose consent had been withdrawn.
 */
@SpringBootTest
@RequiresDocker
class ErasingTheImportsLeavesOnlyWhatIsOursIT extends DatabaseIntegrationTestBase {

    private static final Instant START = Instant.now().minus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TelemetryIntake intake;
    @Autowired private PhoneImports phone;
    @Autowired private CacheManager caches;

    @Test
    @DisplayName("via dalla palestra, dallo screenshot e dalla corsa dal vivo; i .FIT se ne vanno; il passo e gli altri atleti restano")
    void theReadingsOfThePhoneGo() {
        UUID athlete = ItUsers.insert(jdbc, "ritiro-battito");
        UUID other = ItUsers.insert(jdbc, "ritiro-battito-altro");

        UUID gym = workout(athlete, 1, "HEALTHKIT", "IN_APP");
        intake.acceptFromThePhone(athlete, gym, at(1), 600, heart(1));
        UUID screenshot = workout(athlete, 2, "HEALTH_CONNECT", "PHOTO");
        intake.acceptEstimate(athlete, screenshot, at(2), 600, pace(2));
        intake.acceptFromThePhone(athlete, screenshot, at(2), 600, heart(2));
        UUID run = workout(athlete, 3, "HEALTHKIT", "IN_APP");
        recordedLive(athlete, run, 3);
        intake.acceptFromTheRun(athlete, run, at(3), 600, pace(3));
        intake.acceptFromThePhone(athlete, run, at(3), 600, heart(3));
        UUID file = workout(athlete, 4, "HEALTHKIT", "FIT_UPLOAD");
        intake.accept(athlete, file, at(4), 600, heart(4));
        UUID gymWithAFile = workout(athlete, 6, "FIT_UPLOAD", "IN_APP");
        intake.accept(athlete, gymWithAFile, at(6), 600, heart(6));
        jdbc.update("""
                INSERT INTO import_jobs (id, user_id, original_filename, stored_path, file_sha256, status, attempts, created_at)
                VALUES (gen_random_uuid(), ?, 'corsa.fit', 'x/corsa.fit', repeat('a', 64), 'PENDING', 0, now())""", athlete);
        UUID onlyMyono = workout(athlete, 5, "IN_APP", "MANUAL");
        intake.accept(athlete, onlyMyono, at(5), 600, heart(5));
        UUID others = workout(other, 1, "HEALTHKIT", "IN_APP");
        intake.acceptFromThePhone(other, others, at(1), 600, heart(1));
        assertThat(List.of(count(gym, "hr"), count(screenshot, "hr"), count(run, "hr"))).allMatch(rows -> rows > 0);

        phone.eraseAll(athlete);

        assertThat(count(gym, "*")).as("palestra: la serie era tutta del telefono").isZero();
        assertThat(count(screenshot, "hr")).as("screenshot: il battito del telefono").isZero();
        assertThat(count(screenshot, "pace_s_km")).as("screenshot: le sue linee").isPositive();
        assertThat(count(run, "hr")).as("corsa dal vivo: il battito").isZero();
        assertThat(count(run, "pace_s_km")).as("corsa dal vivo: il passo di Myono").isPositive();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM activities WHERE id = ?", Integer.class, file))
                .as("visto solo da un file e dal telefono: importato, se ne va").isZero();
        assertThat(count(file, "*")).isZero();
        assertThat(jdbc.queryForObject("SELECT source FROM activities WHERE id = ?", String.class, gymWithAFile))
                .as("la palestra con un file accanto resta di Myono").isEqualTo("IN_APP");
        assertThat(count(gymWithAFile, "*")).as("senza la serie del file").isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM import_jobs WHERE user_id = ?", Integer.class, athlete))
                .as("e un file in coda non si importa dopo").isZero();
        assertThat(count(onlyMyono, "hr")).as("mai visto dal telefono").isPositive();
        assertThat(count(others, "hr")).as("un altro atleta").isPositive();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM activities WHERE user_id = ? AND series_heart_from_phone",
                Integer.class, athlete)).isZero();
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", athlete, other);
    }

    @Test
    @DisplayName("e uno storico lungo, con le serie già compresse, si cancella lo stesso")
    void aCompressedHistoryGoesToo() {
        UUID athlete = ItUsers.insert(jdbc, "ritiro-compresso");
        for (int day = 60; day < 95; day++) {
            UUID drawn = workout(athlete, day, "HEALTHKIT", "PHOTO");
            jdbc.update("""
                    INSERT INTO telemetry_samples (time, activity_id, user_id, hr, pace_s_km)
                    SELECT ?::timestamptz + n * INTERVAL '1 second', ?, ?, 140, 300 FROM generate_series(1, 3600) n""",
                    java.sql.Timestamp.from(at(day)), drawn, athlete);
            jdbc.update("UPDATE activities SET series_heart_from_phone = TRUE, series_from_photo = TRUE WHERE id = ?",
                    drawn);
        }
        jdbc.query("SELECT compress_chunk(c, true) FROM show_chunks('telemetry_samples', older_than => INTERVAL '30 days') c",
                rs -> { });

        phone.eraseAll(athlete);

        assertThat(jdbc.queryForObject("SELECT count(hr) FROM telemetry_samples WHERE user_id = ?", Integer.class, athlete))
                .as("il battito del telefono").isZero();
        assertThat(jdbc.queryForObject("SELECT count(pace_s_km) FROM telemetry_samples WHERE user_id = ?", Integer.class,
                athlete)).as("le linee dello screenshot").isEqualTo(35 * 3600);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM activities WHERE user_id = ?", Integer.class, athlete))
                .as("gli allenamenti restano").isEqualTo(35);
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    private static Instant at(int day) {
        return START.minus(day, ChronoUnit.DAYS);
    }

    private static List<ParsedSample> heart(int day) {
        List<ParsedSample> samples = new ArrayList<>();
        for (int second = 0; second <= 600; second += 7) {
            samples.add(new ParsedSample(at(day).plusSeconds(second), 140, null, null, null, null, 200f, null));
        }
        return samples;
    }

    private static List<ParsedSample> pace(int day) {
        List<ParsedSample> samples = new ArrayList<>();
        for (int second = 0; second <= 600; second += 5) {
            samples.add(new ParsedSample(at(day).plusSeconds(second), null, 3f, 333f, null, null, null, second * 3f));
        }
        return samples;
    }

    /** A workout two sources saw, the first of which names it. */
    private UUID workout(UUID athlete, int day, String... providers) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type, duration_s, distance_m)
                VALUES (?, ?, ?, ?, ?, 'RUNNING', 600, 1800)""", id, athlete, providers[0], providers[0] + id,
                java.sql.Timestamp.from(at(day)));
        for (String provider : providers) {
            jdbc.update("""
                    INSERT INTO activity_sources (id, user_id, activity_id, provider, external_id, start_time,
                                                  sport_type, duration_s, distance_m, data_quality)
                    VALUES (gen_random_uuid(), ?, ?, ?, ?, ?, 'RUNNING', 600, 1800, 50)""", athlete, id, provider,
                    provider + id, java.sql.Timestamp.from(at(day)));
        }
        return id;
    }

    private void recordedLive(UUID athlete, UUID activity, int day) {
        UUID session = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO workout_sessions (id, user_id, sport, plan_name, started_at, finished_at, moving_s,
                                              distance_m, pauses, client_key)
                VALUES (?, ?, 'RUNNING', 'Corsa', ?, ?, 600, 1800, 0, gen_random_uuid())""", session, athlete,
                java.sql.Timestamp.from(at(day)), java.sql.Timestamp.from(at(day).plusSeconds(600)));
        jdbc.update("UPDATE activity_sources SET external_id = ? WHERE activity_id = ? AND provider = 'IN_APP'",
                session.toString(), activity);
    }

    private int count(UUID activity, String column) {
        return jdbc.queryForObject("SELECT count(" + column + ") FROM telemetry_samples WHERE activity_id = ?",
                Integer.class, activity);
    }

    /** The coach went on reading the erased workouts for six hours, in the summary kept in memory (audit, 25/12). */
    @Test
    @DisplayName("the coach's six months and the home's figures leave the memory with the data, and only this athlete's")
    void whatIsKeptInMemoryGoesToo() {
        UUID athlete = ItUsers.insert(jdbc, "importati-memoria");
        UUID neighbour = ItUsers.insert(jdbc, "importati-memoria-vicino");
        Cache months = caches.getCache(CacheConfig.SIX_MONTHS);
        Cache home = caches.getCache(CacheConfig.DASHBOARD_SUMMARY);
        months.put(athlete, "six months");
        home.put(athlete, "figures");
        months.put(neighbour, "six months");

        phone.eraseAll(athlete);

        assertThat(months.get(athlete)).isNull();
        assertThat(home.get(athlete)).isNull();
        assertThat(months.get(neighbour)).isNotNull();
    }
}
