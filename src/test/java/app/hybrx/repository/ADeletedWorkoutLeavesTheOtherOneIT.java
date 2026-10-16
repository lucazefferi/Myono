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
 * V164: una seduta tornata da fare perché l'allenamento che la chiudeva è stato cancellato la chiude l'altro allenamento
 * di quel giorno (16/10, Luca: «trail running deve valere come una corsa [...] allinea tutto»). Si rifà il suo SQL sulle
 * righe della prova, com'è in produzione: la corsa da fare con il trail accanto, lo sport esatto prima del gemello, un
 * allenamento che ha già chiuso una seduta non ne chiude un'altra.
 */
@SpringBootTest
@RequiresDocker
class ADeletedWorkoutLeavesTheOtherOneIT extends DatabaseIntegrationTestBase {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("la corsa riaperta la chiude il trail; lo sport esatto prima del gemello; uno già usato non chiude altro")
    void theOtherWorkoutClosesTheSession() throws Exception {
        LocalDate yesterday = LocalDate.now(ROME).minusDays(1);
        UUID athlete = ItUsers.insert(jdbc, "v164");
        UUID trail = workout(athlete, "TRAIL", yesterday, 18);
        UUID run = planned(athlete, "RUNNING", yesterday, "PLANNED", null);
        // Due giorni fa: una corsa e un trail, la corsa in programma prende la corsa.
        UUID road = workout(athlete, "RUNNING", yesterday.minusDays(1), 18);
        workout(athlete, "TRAIL", yesterday.minusDays(1), 7);
        UUID exact = planned(athlete, "RUNNING", yesterday.minusDays(1), "PLANNED", null);
        // Tre giorni fa: una palestra che ha già chiuso la sua seduta non ne chiude una seconda.
        UUID gym = workout(athlete, "STRENGTH", yesterday.minusDays(2), 18);
        planned(athlete, "STRENGTH", yesterday.minusDays(2), "DONE", gym);
        UUID second = planned(athlete, "STRENGTH", yesterday.minusDays(2), "PLANNED", null);

        jdbc.execute(Files.readString(Path.of("src/main/resources/db/migration/V164__a_deleted_workout_leaves_the_other_one.sql"),
                StandardCharsets.UTF_8).replaceFirst("SET LOCAL lock_timeout = '5s';", ""));

        assertThat(status(run)).isEqualTo("DONE");
        assertThat(doneBy(run)).isEqualTo(trail);
        assertThat(doneBy(exact)).as("lo sport esatto prima del gemello").isEqualTo(road);
        assertThat(status(second)).as("un allenamento chiude una seduta sola").isEqualTo("PLANNED");
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    private String status(UUID session) {
        return jdbc.queryForObject("SELECT status FROM planned_sessions WHERE id = ?", String.class, session);
    }

    private UUID doneBy(UUID session) {
        return jdbc.queryForObject("SELECT done_activity_id FROM planned_sessions WHERE id = ?", UUID.class, session);
    }

    private UUID workout(UUID athlete, String sport, LocalDate day, int hour) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO activities (id, user_id, start_time, sport_type, title, source, external_id, distance_m, duration_s)
                VALUES (?, ?, ?, ?, 'Prova', 'MANUAL', ?, 4020, 1471)""",
                id, athlete, java.sql.Timestamp.from(day.atTime(hour, 0).atZone(ROME).toInstant()), sport, id.toString());
        return id;
    }

    private UUID planned(UUID athlete, String sport, LocalDate day, String status, UUID doneBy) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO planned_sessions (id, user_id, sport_type, planned_on, status, done_activity_id) "
                + "VALUES (?, ?, ?, ?, ?, ?)", id, athlete, sport, java.sql.Date.valueOf(day), status, doneBy);
        return id;
    }
}
