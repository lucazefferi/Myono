package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.RequiresDocker;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Scan S-144: un risultato dichiarato conta fra i record di corsa solo se è una corsa.
 *
 * <p>{@code athlete_results.sport} esiste per questo - V99: «serve a leggere i numeri: un tempo di
 * 1h20 su una corsa e su un Hyrox non vogliono dire la stessa cosa» - e la query dei record non lo
 * guardava: una cronometro di 10 km in bici, 15 minuti, diventava il record dei 10 km di corsa. Un
 * risultato senza disciplina resta contato, come prima: è la gara di cui l'atleta non l'ha detta.
 */
@SpringBootTest
@RequiresDocker
class ADeclaredRideIsNotARunningRecordIT extends DatabaseIntegrationTestBase {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate RACE_DAY = LocalDate.of(2026, 9, 20);

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ActivityQueryRepository activities;

    private UUID athlete;

    @BeforeEach
    void anAthlete() {
        jdbc.update("DELETE FROM users");
        athlete = app.hybrx.ItUsers.insert(jdbc, "ride");
    }

    private void result(String sport, int metres, int seconds) {
        jdbc.update("""
                INSERT INTO athlete_results (id, user_id, happened_on, sport, duration_s, distance_m)
                VALUES (?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), athlete, RACE_DAY, sport, seconds, metres);
    }

    @Test
    @DisplayName("una cronometro in bici non è il record dei 10 km di corsa")
    void aRideIsNotARun() {
        result("CYCLING", 10_000, 15 * 60);
        result("SWIMMING", 1_000, 20 * 60);

        assertThat(activities.records(athlete, ROME)).isEmpty();
    }

    @Test
    @DisplayName("una corsa dichiarata, o una gara senza disciplina, restano record")
    void aRunAndAnUnsaidRaceCount() {
        result("RUNNING", 10_000, 45 * 60);
        result(null, 5_000, 25 * 60);
        result("CYCLING", 10_000, 15 * 60);

        assertThat(activities.records(athlete, ROME))
                .extracting(record -> record.distance() + " " + record.seconds() + " " + record.declared())
                .containsExactly("5k 1500 true", "10k 2700 true");
    }
}
