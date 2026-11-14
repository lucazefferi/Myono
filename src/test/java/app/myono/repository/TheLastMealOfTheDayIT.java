package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;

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
        UUID athlete = app.myono.ItUsers.insert(jdbc, "eats");
        UUID other = app.myono.ItUsers.insert(jdbc, "other");
        LocalDate today = LocalDate.of(2026, 10, 3);
        meal(athlete, today, "2026-10-03T06:00:00Z");
        meal(athlete, today, "2026-10-03T11:30:00Z");
        meal(athlete, today.minusDays(1), "2026-10-02T19:00:00Z");
        meal(other, today, "2026-10-03T12:45:00Z");

        assertThat(entries.lastLoggedBetween(athlete, today, today)).isEqualTo(Instant.parse("2026-10-03T11:30:00Z"));
        assertThat(entries.lastLoggedBetween(athlete, today.plusDays(1), today.plusDays(1))).isNull();
    }

    /**
     * Dal 14/11 un pasto si registra anche su un giorno passato, e il parere del cibo legge oggi e ieri: conta l'ora in cui
     * il pasto e' stato scritto, anche se va su ieri, e un pasto su tre giorni fa resta fuori dai due giorni.
     */
    @Test
    @DisplayName("fra ieri e oggi conta l'ora di scrittura, anche di un pasto messo su ieri dopo; tre giorni fa resta fuori")
    void aPastMealCountsWhenItWasWritten() {
        jdbc.update("DELETE FROM users");
        UUID athlete = app.myono.ItUsers.insert(jdbc, "eats");
        LocalDate today = LocalDate.of(2026, 11, 14);
        meal(athlete, today, "2026-11-14T07:00:00Z");
        meal(athlete, today.minusDays(1), "2026-11-14T09:30:00Z");
        meal(athlete, today.minusDays(3), "2026-11-14T10:15:00Z");

        assertThat(entries.lastLoggedBetween(athlete, today.minusDays(1), today))
                .isEqualTo(Instant.parse("2026-11-14T09:30:00Z"));
    }

    private void meal(UUID athlete, LocalDate day, String at) {
        jdbc.update("""
                INSERT INTO nutrition_entries (id, user_id, logged_on, description, source, created_at)
                VALUES (?, ?, ?, 'pasta', 'TEXT', CAST(? AS TIMESTAMPTZ))
                """, UUID.randomUUID(), athlete, day, at);
    }
}
