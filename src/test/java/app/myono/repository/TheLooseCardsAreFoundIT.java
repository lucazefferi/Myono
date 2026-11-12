package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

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
import app.myono.model.PlannedSession;

/**
 * Le schede in calendario senza un piano (31/10, Luca: «Il piano palestra non appare quindi non posso cancellarlo»): la
 * query della carta di «Piani di allenamento» trova solo le sedute da fare, da oggi, di una scheda e di nessun piano, e
 * solo dell'atleta.
 */
@SpringBootTest
@RequiresDocker
class TheLooseCardsAreFoundIT extends DatabaseIntegrationTestBase {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlannedSessionRepository sessions;

    @Test
    @DisplayName("da fare, da oggi, di una scheda e di nessun piano, dell'atleta: le altre no")
    void onlyTheLooseOnes() {
        UUID mine = ItUsers.insert(jdbc, "sciolte-mie");
        UUID theirs = ItUsers.insert(jdbc, "sciolte-altrui");
        UUID card = card(mine);
        UUID plan = UUID.randomUUID();
        jdbc.update("INSERT INTO macro_cycles (id, user_id, race_on, started_on) VALUES (?, ?, current_date + 30,"
                + " current_date)", plan, mine);

        UUID loose = session(mine, card, null, "PLANNED", 2);
        UUID today = session(mine, card, null, "PLANNED", 0);
        session(mine, card, plan, "PLANNED", 2);
        session(mine, null, null, "PLANNED", 2);
        session(mine, card, null, "DONE", 2);
        session(mine, card, null, "PLANNED", -1);
        session(theirs, card(theirs), null, "PLANNED", 2);

        List<PlannedSession> found = sessions.looseCards(mine, java.time.LocalDate.now());

        assertThat(found).extracting(PlannedSession::getId).containsExactlyInAnyOrder(loose, today);
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", mine, theirs);
    }

    private UUID card(UUID athlete) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO training_plans (id, user_id, name) VALUES (?, ?, 'Spinta')", id, athlete);
        return id;
    }

    private UUID session(UUID athlete, UUID card, UUID plan, String status, int inDays) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO planned_sessions (id, user_id, sport_type, planned_on, plan_id, macro_cycle_id, status)"
                + " VALUES (?, ?, 'STRENGTH', current_date + ?, ?, ?, ?)", id, athlete, inDays, card, plan, status);
        return id;
    }
}
