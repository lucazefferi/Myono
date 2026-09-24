package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;

/**
 * «Sono migliorato?» conta tutti gli allenamenti dei due periodi, e il passo è quello della corsa.
 *
 * <p>Giro 3 dello scan (C-2). Lo strumento sommava in Java la prima pagina, venti righe, e faceva la
 * media dei passi di tutte le discipline. Un atleta che il mese scorso correva 15 volte a 5:30/km e
 * quest'ultimo mese ha corso 15 volte a 5:10/km camminando altre 15 volte si sentiva dire «passo
 * peggiorato del 47%, distanza invariata»: la corsa era più veloce del 6% e il volume salito della
 * metà.
 */
@SpringBootTest
@RequiresDocker
class AmIImprovingCountsEveryWorkoutIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private CoachTools tools;

    private void workout(UUID athlete, Instant when, String sport, int metres, int secondsPerKm) {
        jdbc.update("""
                INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type,
                                        duration_s, distance_m, avg_pace_s_km)
                VALUES (?, ?, 'STRAVA', ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), athlete, UUID.randomUUID().toString(), Timestamp.from(when),
                sport, metres / 1000 * secondsPerKm, metres, secondsPerKm);
    }

    @Test
    @DisplayName("trenta allenamenti nel mese e la corsa più veloce: lo strumento lo dice")
    @SuppressWarnings("unchecked")
    void everyWorkoutAndTheRunningPace() {
        UUID athlete = ItUsers.insert(jdbc, "improving");
        Instant now = Instant.now();
        for (int day = 1; day <= 15; day++) {
            workout(athlete, now.minus(day, ChronoUnit.DAYS).minus(2, ChronoUnit.HOURS), "RUNNING", 8000, 310);
            workout(athlete, now.minus(day, ChronoUnit.DAYS).minus(5, ChronoUnit.HOURS), "WALKING", 4000, 720);
            workout(athlete, now.minus(30 + day, ChronoUnit.DAYS), "RUNNING", 8000, 330);
        }

        Map<String, Object> compared = tools.comparePeriods(30,
                new ToolContext(Map.of(CoachTools.USER_ID_KEY, athlete)));

        Map<String, Object> current = (Map<String, Object>) compared.get("current");
        Map<String, Object> previous = (Map<String, Object>) compared.get("previous");
        assertThat(current.get("sessions")).isEqualTo(30);
        assertThat(((Number) current.get("distanceKm")).doubleValue()).isEqualTo(180.0);
        assertThat(((Number) current.get("runningPaceSecPerKm")).doubleValue()).isEqualTo(310.0);
        assertThat(((Number) previous.get("runningPaceSecPerKm")).doubleValue()).isEqualTo(330.0);
        assertThat(((Number) compared.get("deltaDistancePercent")).doubleValue()).isEqualTo(50.0);
        assertThat(((Number) compared.get("deltaRunningPacePercent")).doubleValue())
                .as("più veloce è un numero negativo").isLessThan(0);
    }
}
