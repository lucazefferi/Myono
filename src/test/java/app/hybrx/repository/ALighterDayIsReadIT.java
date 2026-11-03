package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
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
 * La domanda di «Esegui» nella settimana di scarico (03/11, V195): oggi c'è da fare la seduta di questa scheda in una
 * settimana di scarico di un piano? La stessa scheda, lo stesso giorno, ancora da fare, dell'atleta - su PostgreSQL,
 * perché una query che ha girato solo contro un mock non ha girato.
 */
@SpringBootTest
@RequiresDocker
class ALighterDayIsReadIT extends DatabaseIntegrationTestBase {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private WorkoutSessionRepository workouts;

    @Test
    @DisplayName("la scheda di oggi, da fare e di scarico: sì; un altro giorno, un'altra scheda, già fatta o di un altro: no")
    void onlyTodaysOpenLighterSessionOfThatCard() {
        UUID mine = ItUsers.insert(jdbc, "scarico-mio");
        UUID theirs = ItUsers.insert(jdbc, "scarico-altrui");
        UUID legs = card(mine, "Gambe");
        UUID push = card(mine, "Spinta");
        UUID pull = card(mine, "Tirata");
        UUID arms = card(mine, "Braccia");
        UUID theirLegs = card(theirs, "Gambe");

        session(mine, legs, 0, "PLANNED", true);
        session(mine, push, 0, "PLANNED", false);
        session(mine, pull, 1, "PLANNED", true);
        session(mine, arms, 0, "DONE", true);
        session(theirs, theirLegs, 0, "PLANNED", true);

        LocalDate today = jdbc.queryForObject("SELECT current_date", LocalDate.class);
        assertThat(workouts.lighterToday(mine, legs, today)).as("la seduta di oggi, da fare, di scarico").isTrue();
        assertThat(workouts.lighterToday(mine, push, today)).as("una settimana normale").isFalse();
        assertThat(workouts.lighterToday(mine, pull, today)).as("lo scarico è domani").isFalse();
        assertThat(workouts.lighterToday(mine, pull, today.plusDays(1))).as("e domani lo è").isTrue();
        assertThat(workouts.lighterToday(mine, arms, today)).as("già fatta").isFalse();
        assertThat(workouts.lighterToday(mine, theirLegs, today)).as("la scheda di un altro").isFalse();
        assertThat(workouts.lighterToday(theirs, legs, today)).as("un altro con la mia scheda").isFalse();
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", mine, theirs);
    }

    private UUID card(UUID athlete, String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO training_plans (id, user_id, name) VALUES (?, ?, ?)", id, athlete, name);
        return id;
    }

    private void session(UUID athlete, UUID card, int inDays, String status, boolean lighter) {
        jdbc.update("INSERT INTO planned_sessions (id, user_id, sport_type, planned_on, plan_id, status, lighter)"
                + " VALUES (?, ?, 'STRENGTH', current_date + ?, ?, ?, ?)", UUID.randomUUID(), athlete, inDays, card,
                status, lighter);
    }
}
