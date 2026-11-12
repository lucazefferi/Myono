package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Una corsa di 4,75 km non è il record dei 5 km, su un PostgreSQL vero.
 *
 * <p><b>Scan S-076.</b> Le fasce partivano dal 94% della distanza: 4,75 km in 21:50 batteva un 5,0 km
 * vero in 22:30, solo perché era più corta.
 */
@SpringBootTest
@RequiresDocker
class AShortRunIsNotARecordIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ActivityQueryRepository activities;

    private void run(UUID athlete, double metres, int seconds) {
        jdbc.update("""
                INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type,
                                        duration_s, distance_m)
                VALUES (?, ?, 'STRAVA', ?, now(), 'RUNNING', ?, ?)
                """, UUID.randomUUID(), athlete, UUID.randomUUID().toString(), seconds, metres);
    }

    @Test
    @DisplayName("il record dei 5 km è il 5 km vero, non la corsa più corta")
    void theRealDistanceHoldsTheRecord() {
        jdbc.update("DELETE FROM users");
        UUID athlete = app.myono.ItUsers.insert(jdbc, "record");
        run(athlete, 4750, 21 * 60 + 50);
        run(athlete, 5000, 22 * 60 + 30);
        run(athlete, 4980, 23 * 60);

        var fiveK = activities.records(athlete, java.time.ZoneOffset.UTC).stream()
                .filter(record -> record.distance().equals("5k"))
                .findFirst()
                .orElseThrow();

        assertThat(fiveK.seconds()).isEqualTo(22 * 60 + 30);
    }
}
