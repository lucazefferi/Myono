package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.dto.ActivitySummary;
import app.myono.model.AthleteEvent;

/**
 * La gara e la sua corsa su PostgreSQL vero (V133, 04/10: «bisogna che siano collegate»): le attività dei
 * giorni delle gare in una query, la scelta scritta sulle sole due colonne, una corsa cancellata che svuota
 * la colonna e lascia la gara, e un altro atleta che non scrive niente.
 */
@SpringBootTest
@RequiresDocker
class ARaceKeepsItsRunIT extends DatabaseIntegrationTestBase {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate SUNDAY = LocalDate.of(2026, 9, 27);

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ActivityQueryRepository activities;
    @Autowired
    private AthleteEventRepository events;

    @Test
    @DisplayName("le attività dei giorni delle gare, la scelta, e la corsa cancellata che lascia la gara")
    void aRaceKeepsItsRun() {
        UUID athlete = ItUsers.insert(jdbc, "gara-e-corsa");
        UUID someoneElse = ItUsers.insert(jdbc, "gara-di-altri");
        UUID run = activity(athlete, "2026-09-27T07:31:00Z");
        UUID evening = activity(athlete, "2026-09-27T16:00:00Z");
        activity(athlete, "2026-09-26T07:31:00Z");
        UUID lateNight = activity(athlete, "2026-09-27T22:30:00Z");
        UUID race = race(athlete);
        UUID othersRace = race(someoneElse);

        List<ActivitySummary> sunday = activities.findOnDays(athlete, List.of(SUNDAY), ROME, 50);
        assertThat(sunday).extracting(ActivitySummary::id)
                .as("la domenica di Roma, dalla più vecchia; le 22:30 UTC sono già lunedì")
                .containsExactly(run, evening);
        assertThat(sunday).noneMatch(row -> row.id().equals(lateNight));

        assertThat(events.chooseRun(athlete, race, run)).isEqualTo(1);
        AthleteEvent chosen = events.findByIdAndUserId(race, athlete).orElseThrow();
        assertThat(chosen.getActivityId()).isEqualTo(run);
        assertThat(chosen.isActivityChosen()).isTrue();

        assertThat(events.chooseRun(athlete, othersRace, run)).as("la gara di un altro").isZero();

        jdbc.update("DELETE FROM activities WHERE id = ?", run);
        AthleteEvent afterDelete = events.findByIdAndUserId(race, athlete).orElseThrow();
        assertThat(afterDelete.getActivityId()).as("la corsa se n'è andata, la gara resta").isNull();
        assertThat(afterDelete.isActivityChosen()).isTrue();

        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", athlete, someoneElse);
    }

    private UUID activity(UUID athlete, String at) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO activities (id, user_id, start_time, sport_type, title, source, external_id,
                                        duration_s, distance_m)
                VALUES (?, ?, ?, 'RUNNING', 'Corsa', 'MANUAL', ?, 6127, 21100)""",
                id, athlete, Timestamp.from(Instant.parse(at)), id.toString());
        return id;
    }

    private UUID race(UUID athlete) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO athlete_events (id, user_id, event_on, kind, title, starts_at)
                VALUES (?, ?, ?, 'RACE', 'Mezza di Verona', '09:30')""",
                id, athlete, java.sql.Date.valueOf(SUNDAY));
        return id;
    }
}
