package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;

/**
 * La progressione che arriva al coach conta anche il tempo di gara dichiarato.
 *
 * <p><b>Scan S-169.</b> I record univano allenamenti e risultati dichiarati, e davano 42:00 sui 10 km;
 * la progressione per distanza, l'unica che arriva al prompt, leggeva solo gli allenamenti e dava
 * 43:30. Il coach commentava un migliore che non era il migliore. Adesso legge lo stesso ramo, con la
 * stessa regola: solo la corsa, o la gara di cui l'atleta non ha detto la disciplina (S-144).
 */
@SpringBootTest
@RequiresDocker
class TheCoachSeesTheDeclaredRaceTimeIT extends DatabaseIntegrationTestBase {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ActivityQueryRepository activities;

    private UUID athlete;

    @BeforeEach
    void anAthlete() {
        jdbc.update("DELETE FROM users");
        athlete = app.myono.ItUsers.insert(jdbc, "declared");
    }

    @Test
    @DisplayName("un 10 km corso in 43:30 e una gara dichiarata in 42:00: il migliore è 42:00, di quel giorno")
    void theDeclaredTimeIsTheBest() {
        jdbc.update("""
                INSERT INTO activities (id, user_id, start_time, sport_type, source, duration_s, distance_m)
                VALUES (?, ?, ?, 'RUNNING', 'FIT_UPLOAD', 2610, 10000)
                """, UUID.randomUUID(), athlete, java.sql.Timestamp.from(Instant.parse("2026-09-06T07:00:00Z")));
        result("RUNNING", LocalDate.of(2026, 9, 20), 2520, 10000);
        result("CYCLING", LocalDate.of(2026, 9, 21), 900, 10000);

        var running = activities.distanceProgress(athlete, ROME).stream()
                .filter(row -> "10k".equals(row.bucket()) && "RUNNING".equals(row.sport()))
                .findFirst().orElseThrow();

        assertThat(running.bestSeconds()).isEqualTo(2520);
        assertThat(running.bestOn()).isEqualTo(LocalDate.of(2026, 9, 20));
        assertThat(running.attempts()).as("la corsa e la gara, non la bici").isEqualTo(2);
    }

    private void result(String sport, LocalDate day, int seconds, int metres) {
        jdbc.update("""
                INSERT INTO athlete_results (id, user_id, happened_on, sport, duration_s, distance_m)
                VALUES (?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), athlete, day, sport, seconds, metres);
    }
}
