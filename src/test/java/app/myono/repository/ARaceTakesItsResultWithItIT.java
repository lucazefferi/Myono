package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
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
 * Una gara tolta dal calendario porta via il suo risultato.
 *
 * <p><b>Scan S-176.</b> V99 aveva scelto {@code ON DELETE SET NULL}: «cancellare una gara dal
 * calendario non può cancellare il tempo». Il tempo però restava senza gara, e nessuna pagina mostra
 * un risultato senza gara: la frequenza e la nota che l'atleta credeva cancellate restavano, non si
 * potevano vedere né togliere, e il tempo contava ancora nei record. Deciso da Luca il 24/09: il
 * risultato va via con la gara (V115, che toglie anche quelli già rimasti orfani).
 */
@SpringBootTest
@RequiresDocker
class ARaceTakesItsResultWithItIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;

    private UUID athlete;

    @BeforeEach
    void anAthlete() {
        jdbc.update("DELETE FROM users");
        athlete = app.myono.ItUsers.insert(jdbc, "race");
    }

    @Test
    @DisplayName("tolta la gara, il suo tempo non c'è più; l'altra gara tiene il suo")
    void theResultGoesWithTheRace() {
        UUID removed = race(LocalDate.of(2026, 9, 20));
        UUID kept = race(LocalDate.of(2026, 9, 27));
        result(removed, 45 * 60);
        result(kept, 44 * 60);

        jdbc.update("DELETE FROM athlete_events WHERE id = ? AND user_id = ?", removed, athlete);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM athlete_results WHERE user_id = ?",
                Integer.class, athlete)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT event_id FROM athlete_results WHERE user_id = ?",
                UUID.class, athlete)).isEqualTo(kept);
    }

    private UUID race(LocalDate day) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO athlete_events (id, user_id, event_on, kind, title) VALUES (?, ?, ?, 'RACE', 'Gara')",
                id, athlete, day);
        return id;
    }

    private void result(UUID race, int seconds) {
        jdbc.update("""
                INSERT INTO athlete_results (id, user_id, event_id, happened_on, sport, duration_s, distance_m)
                VALUES (?, ?, ?, DATE '2026-09-20', 'RUNNING', ?, 10000)
                """, UUID.randomUUID(), athlete, race, seconds);
    }
}
