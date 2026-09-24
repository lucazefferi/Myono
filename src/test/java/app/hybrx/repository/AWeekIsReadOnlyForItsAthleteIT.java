package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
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

/**
 * Le sedute di una settimana si leggono con l'atleta nella query (scan, giro 3, S-172): gli id di un
 * altro atleta, messi nella stessa lista, non tornano.
 */
@SpringBootTest
@RequiresDocker
class AWeekIsReadOnlyForItsAthleteIT extends DatabaseIntegrationTestBase {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PlannedSessionRepository sessions;

    @Test
    @DisplayName("gli id di un altro atleta nella lista non tornano")
    void anotherAthletesIdsDoNotComeBack() {
        UUID mine = ItUsers.insert(jdbc, "settimana-mia");
        UUID theirs = ItUsers.insert(jdbc, "settimana-altrui");
        UUID myRun = session(mine);
        UUID theirRun = session(theirs);

        List<PlannedSession> read = sessions.findByUserIdAndIdIn(mine, List.of(myRun, theirRun));

        assertThat(read).extracting(PlannedSession::getId).containsExactly(myRun);
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", mine, theirs);
    }

    private UUID session(UUID athlete) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO planned_sessions (id, user_id, sport_type, planned_on) VALUES (?, ?, 'RUNNING', current_date)",
                id, athlete);
        return id;
    }
}
