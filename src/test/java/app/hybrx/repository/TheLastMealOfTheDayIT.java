package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.RequiresDocker;

/**
 * L'ora dell'ultimo pasto di un giorno, dell'atleta e di quel giorno solo (03/10): il parere del cibo scritto prima non si
 * mostra piu' (DashboardCommentService.stored).
 */
@SpringBootTest
@RequiresDocker
class TheLastMealOfTheDayIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private NutritionEntryRepository entries;

    @Test
    @DisplayName("l'ultimo pasto del giorno, non quello di ieri ne' quello di un altro atleta; null senza pasti")
    void theLatestOfThatDay() {
        jdbc.update("DELETE FROM users");
        UUID athlete = app.hybrx.ItUsers.insert(jdbc, "eats");
        UUID other = app.hybrx.ItUsers.insert(jdbc, "other");
        LocalDate today = LocalDate.of(2026, 10, 3);
        meal(athlete, today, "2026-10-03T06:00:00Z");
        meal(athlete, today, "2026-10-03T11:30:00Z");
        meal(athlete, today.minusDays(1), "2026-10-02T19:00:00Z");
        meal(other, today, "2026-10-03T12:45:00Z");

        assertThat(entries.lastLoggedAt(athlete, today)).isEqualTo(Instant.parse("2026-10-03T11:30:00Z"));
        assertThat(entries.lastLoggedAt(athlete, today.plusDays(1))).isNull();
    }

    private void meal(UUID athlete, LocalDate day, String at) {
        jdbc.update("""
                INSERT INTO nutrition_entries (id, user_id, logged_on, description, source, created_at)
                VALUES (?, ?, ?, 'pasta', 'TEXT', CAST(? AS TIMESTAMPTZ))
                """, UUID.randomUUID(), athlete, day, at);
    }
}
