package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;
import app.hybrx.model.PlannedSession;
import app.hybrx.model.SportType;

/**
 * Le sedute scritte a mano che un piano nuovo della stessa disciplina conta fra le sue (Luca, 02/11: «Le sedute scritte a
 * mano devono contare come piano»; `docs/lavoro/DA-FARE.md` §65, passo 0): da fare, di nessun piano, nella finestra con i
 * due estremi compresi, nelle discipline chieste, e solo dell'atleta.
 */
@SpringBootTest
@RequiresDocker
class TheHandWrittenSessionsAreCountedIT extends DatabaseIntegrationTestBase {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlannedSessionRepository sessions;

    @Test
    @DisplayName("da fare, di nessun piano, dal primo all'ultimo giorno compresi, nelle discipline chieste, dell'atleta")
    void onlyTheHandWrittenOnesOfTheDiscipline() {
        UUID mine = ItUsers.insert(jdbc, "a-mano-mie");
        UUID theirs = ItUsers.insert(jdbc, "a-mano-altrui");
        UUID plan = UUID.randomUUID();
        jdbc.update("INSERT INTO macro_cycles (id, user_id, race_on, started_on) VALUES (?, ?, current_date + 30,"
                + " current_date)", plan, mine);
        UUID card = UUID.randomUUID();
        jdbc.update("INSERT INTO training_plans (id, user_id, name) VALUES (?, ?, 'Gambe')", card, mine);

        UUID first = session(mine, "STRENGTH", null, null, "PLANNED", 2);
        UUID last = session(mine, "STRENGTH", null, null, "PLANNED", 9);
        UUID withItsCard = session(mine, "STRENGTH", card, null, "PLANNED", 5);
        UUID training = session(mine, "TRAINING", null, null, "PLANNED", 6);
        session(mine, "STRENGTH", null, null, "PLANNED", 1);
        session(mine, "STRENGTH", null, null, "PLANNED", 10);
        session(mine, "RUNNING", null, null, "PLANNED", 4);
        session(mine, "STRENGTH", null, null, "DONE", 4);
        session(mine, "STRENGTH", null, null, "SKIPPED", 4);
        session(mine, "STRENGTH", null, plan, "PLANNED", 4);
        session(theirs, "STRENGTH", null, null, "PLANNED", 4);

        LocalDate today = jdbc.queryForObject("SELECT current_date", LocalDate.class);
        List<PlannedSession> found = sessions.handWrittenBetween(mine, today.plusDays(2), today.plusDays(9),
                Set.of(SportType.STRENGTH, SportType.TRAINING));

        assertThat(found).extracting(PlannedSession::getId)
                .as("nell'ordine del calendario, senza la corsa, le chiuse, quelle di un piano e quelle di un altro")
                .containsExactly(first, withItsCard, training, last);
        assertThat(sessions.handWrittenBetween(theirs, today.plusDays(2), today.plusDays(9),
                Set.of(SportType.RUNNING))).as("l'altro atleta non ha corse scritte a mano").isEmpty();
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", mine, theirs);
    }

    private UUID session(UUID athlete, String sport, UUID card, UUID plan, String status, int inDays) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO planned_sessions (id, user_id, sport_type, planned_on, plan_id, macro_cycle_id, status)"
                + " VALUES (?, ?, ?, current_date + ?, ?, ?, ?)", id, athlete, sport, inDays, card, plan, status);
        return id;
    }
}
