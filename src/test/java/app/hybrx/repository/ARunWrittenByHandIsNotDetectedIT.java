package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.ZoneId;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;

/**
 * Un record corso con l'orologio è «Rilevato»; uno scritto a mano no (scan, giro 3, S-170).
 *
 * <p>La query dei record scriveva «non dichiarato» per ogni allenamento, anche per quelli con
 * {@code source = 'MANUAL'}: una 10 km scritta a mano in 40:00 diventava un record «Rilevato» - un
 * numero dell'atleta presentato come misurato, la confusione di S-068 su un'altra pagina.
 */
@SpringBootTest
@RequiresDocker
class ARunWrittenByHandIsNotDetectedIT extends DatabaseIntegrationTestBase {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ActivityQueryRepository activities;

    @Test
    @DisplayName("la 10 km scritta a mano è un allenamento a mano, la 5 km dell'orologio è «rilevata»")
    void theOriginIsSaid() {
        UUID athlete = ItUsers.insert(jdbc, "record-a-mano");
        run(athlete, "MANUAL", 10_000, 40 * 60);
        run(athlete, "FIT_UPLOAD", 5_000, 21 * 60);

        assertThat(activities.records(athlete, ROME))
                .extracting(record -> record.distance() + " " + record.origin())
                .containsExactly("5k detected", "10k manual");
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    private void run(UUID athlete, String source, int metres, int seconds) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO activities (id, user_id, start_time, sport_type, title, source, external_id,
                                        distance_m, duration_s)
                VALUES (?, ?, now() - interval '3 days', 'RUNNING', 'Corsa', ?, ?, ?, ?)""",
                id, athlete, source, id.toString(), metres, seconds);
    }
}
