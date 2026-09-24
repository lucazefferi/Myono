package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;
import app.hybrx.dto.ActivityFilter;
import app.hybrx.dto.ActivitySummary;

/**
 * Un giorno del filtro è un giorno dell'atleta, non di Greenwich (scan, giro 3, S-165).
 *
 * <p>Il filtro per data trasformava i giorni in istanti a mezzanotte UTC: una corsa alle 00:30 di
 * Roma del 24 cadeva il 23, e «l'allenamento di oggi» del coach non la trovava - proprio il difetto
 * che il javadoc di {@code getTodayWorkout} diceva corretto, spostato di un piano.
 */
@SpringBootTest
@RequiresDocker
class ARunAfterMidnightIsTodaysIT extends DatabaseIntegrationTestBase {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate DAY = LocalDate.of(2026, 9, 24);

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ActivityQueryRepository activities;

    @Test
    @DisplayName("la corsa delle 00:30 di Roma è del 24, e quella delle 23:30 del 23 no")
    void theDayIsTheAthletes() {
        UUID athlete = ItUsers.insert(jdbc, "mezzanotte");
        UUID afterMidnight = run(athlete, DAY.atTime(0, 30).atZone(ROME));
        run(athlete, DAY.minusDays(1).atTime(23, 30).atZone(ROME));

        assertThat(activities.findNewest(athlete, new ActivityFilter(null, DAY, DAY, ROME), 10))
                .extracting(ActivitySummary::id).containsExactly(afterMidnight);
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    private UUID run(UUID athlete, ZonedDateTime at) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO activities (id, user_id, start_time, sport_type, title, source, external_id)
                VALUES (?, ?, ?, 'RUNNING', 'Corsa', 'MANUAL', ?)""",
                id, athlete, java.sql.Timestamp.from(at.toInstant()), id.toString());
        return id;
    }
}
