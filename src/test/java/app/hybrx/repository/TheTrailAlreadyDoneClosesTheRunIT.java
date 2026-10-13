package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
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
 * V161: un trail salvato prima della regola del 13/10 chiude la corsa dello stesso giorno, una volta (Luca: «Non
 * considera il trail running come corsa»). La migrazione e' gia' girata all'avvio: qui si rifà il suo SQL sulle righe
 * della prova, che e' come la troverà ogni database in produzione.
 */
@SpringBootTest
@RequiresDocker
class TheTrailAlreadyDoneClosesTheRunIT extends DatabaseIntegrationTestBase {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("il trail di oggi chiude la corsa di oggi; un trail che ha già chiuso una seduta no; una saltata resta saltata")
    void theTrailClosesTheRun() throws Exception {
        LocalDate today = LocalDate.now(ROME);
        UUID athlete = ItUsers.insert(jdbc, "v161");
        UUID trail = workout(athlete, "TRAIL", today);
        UUID run = planned(athlete, "RUNNING", today, "PLANNED", null);
        UUID skipped = planned(athlete, "WALKING", today.minusDays(1), "SKIPPED", null);
        workout(athlete, "HIKING", today.minusDays(1));
        UUID hikeThatClosed = workout(athlete, "HIKING", today.minusDays(2));
        planned(athlete, "HIKING", today.minusDays(2), "DONE", hikeThatClosed);
        UUID walk = planned(athlete, "WALKING", today.minusDays(2), "PLANNED", null);

        jdbc.execute(Files.readString(Path.of("src/main/resources/db/migration/V161__a_trail_closes_the_run_already_done.sql"),
                StandardCharsets.UTF_8).replaceFirst("SET LOCAL lock_timeout = '5s';", ""));

        assertThat(status(run)).isEqualTo("DONE");
        assertThat(jdbc.queryForObject("SELECT done_activity_id FROM planned_sessions WHERE id = ?", UUID.class, run))
                .isEqualTo(trail);
        assertThat(status(skipped)).as("una seduta saltata resta saltata").isEqualTo("SKIPPED");
        assertThat(status(walk)).as("il trekking aveva già chiuso il suo trekking").isEqualTo("PLANNED");
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    private String status(UUID session) {
        return jdbc.queryForObject("SELECT status FROM planned_sessions WHERE id = ?", String.class, session);
    }

    private UUID workout(UUID athlete, String sport, LocalDate day) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO activities (id, user_id, start_time, sport_type, title, source, external_id, distance_m, duration_s)
                VALUES (?, ?, ?, ?, 'Prova', 'MANUAL', ?, 6000, 2029)""",
                id, athlete, java.sql.Timestamp.from(day.atTime(9, 0).atZone(ROME).toInstant()), sport, id.toString());
        return id;
    }

    private UUID planned(UUID athlete, String sport, LocalDate day, String status, UUID doneBy) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO planned_sessions (id, user_id, sport_type, planned_on, status, done_activity_id) "
                + "VALUES (?, ?, ?, ?, ?, ?)", id, athlete, sport, java.sql.Date.valueOf(day), status, doneBy);
        return id;
    }
}
