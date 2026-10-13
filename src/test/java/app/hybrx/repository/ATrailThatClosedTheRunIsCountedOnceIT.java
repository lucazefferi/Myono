package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;
import app.hybrx.model.SportType;

/**
 * Un trail che ha chiuso la corsa in programma conta come corsa, una volta (13/10).
 *
 * <p>Da quando corsa e trail si chiudono a vicenda ({@code SportType.closes}), la settimana leggeva la corsa fatta dalla
 * seduta chiusa e il trail dall'allenamento: «Corsa 1/1» e sotto «1 Trail running in più», con la percentuale oltre il
 * 100% per una seduta sola. Un allenamento che ha chiuso una seduta si conta con lo sport della seduta, chilometri
 * compresi; uno che non ne ha chiusa nessuna resta del suo sport.
 */
@SpringBootTest
@RequiresDocker
class ATrailThatClosedTheRunIsCountedOnceIT extends DatabaseIntegrationTestBase {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate MONDAY = LocalDate.of(2026, 10, 12);

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private WeekProgressRepository weeks;

    @Test
    @DisplayName("il trail che ha chiuso la corsa è una corsa, con i suoi km; un trail senza seduta resta trail")
    void countedOnceAsTheSessionsSport() {
        UUID athlete = ItUsers.insert(jdbc, "trail-corsa");
        UUID closing = workout(athlete, "TRAIL", MONDAY.plusDays(1), 8000);
        jdbc.update("INSERT INTO planned_sessions (id, user_id, sport_type, planned_on, status, done_activity_id) "
                        + "VALUES (?, ?, 'RUNNING', ?, 'DONE', ?)",
                UUID.randomUUID(), athlete, java.sql.Date.valueOf(MONDAY.plusDays(1)), closing);
        workout(athlete, "TRAIL", MONDAY.plusDays(3), 12000);

        Map<SportType, WeekProgressRepository.WeekTotals> week =
                weeks.since(athlete, MONDAY.atStartOfDay(ROME).toInstant(), ROME);

        assertThat(week.get(SportType.RUNNING).days()).isEqualTo(1);
        assertThat(week.get(SportType.RUNNING).distanceMeters()).isEqualTo(8000.0);
        assertThat(week.get(SportType.TRAIL).days()).as("solo il trail del giovedì").isEqualTo(1);
        assertThat(week.get(SportType.TRAIL).distanceMeters()).isEqualTo(12000.0);
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    private UUID workout(UUID athlete, String sport, LocalDate day, int metres) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO activities (id, user_id, start_time, sport_type, title, source, external_id, distance_m)
                VALUES (?, ?, ?, ?, 'Trail', 'MANUAL', ?, ?)""",
                id, athlete, java.sql.Timestamp.from(day.atTime(9, 0).atZone(ROME).toInstant()), sport, id.toString(),
                metres);
        return id;
    }
}
