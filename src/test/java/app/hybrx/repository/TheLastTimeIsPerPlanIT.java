package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;
import app.hybrx.dto.PlanLastDone;

/**
 * «Ultima volta 8 giorni fa» su ogni carta di «Scegli la scheda» (23/10), e «tocca a lei», che ne viene: una query sola per
 * tutte le schede, su un PostgreSQL vero. Per scheda la seduta finita piu' recente; una seduta aperta non conta, una senza
 * scheda nemmeno, e le sedute dell'atleta accanto restano sue.
 */
@SpringBootTest
@RequiresDocker
class TheLastTimeIsPerPlanIT extends DatabaseIntegrationTestBase {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private WorkoutSessionRepository sessions;

    @Test
    @DisplayName("per scheda, l'inizio della seduta finita piu' recente: non l'aperta, non quella senza scheda, non del vicino")
    void theLatestFinishedOnePerPlan() {
        UUID athlete = ItUsers.insert(jdbc, "ultima-volta");
        UUID neighbour = ItUsers.insert(jdbc, "ultima-volta-vicino");
        UUID legs = plan(athlete, "Gambe");
        UUID push = plan(athlete, "Spinta");
        UUID never = plan(athlete, "Mai fatta");
        UUID theirs = plan(neighbour, "Gambe");
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);

        session(athlete, legs, now.minus(Duration.ofDays(20)), true);
        session(athlete, legs, now.minus(Duration.ofDays(8)), true);
        session(athlete, legs, now.minus(Duration.ofHours(2)), false);
        session(athlete, push, now.minus(Duration.ofDays(1)), true);
        session(athlete, null, now.minus(Duration.ofHours(5)), true);
        session(neighbour, theirs, now.minus(Duration.ofHours(1)), true);

        Map<UUID, Instant> mine = sessions.lastDoneByPlan(athlete).stream()
                .collect(Collectors.toMap(PlanLastDone::planId, PlanLastDone::startedAt));
        assertThat(mine).containsOnlyKeys(legs, push);
        assertThat(mine.get(legs)).as("la piu' recente finita, non quella aperta di due ore fa")
                .isEqualTo(now.minus(Duration.ofDays(8)));
        assertThat(mine.get(push)).isEqualTo(now.minus(Duration.ofDays(1)));
        assertThat(mine).doesNotContainKey(never).doesNotContainKey(theirs);

        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", athlete, neighbour);
    }

    private UUID plan(UUID athlete, String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO training_plans (id, user_id, name) VALUES (?, ?, ?)", id, athlete, name);
        return id;
    }

    private void session(UUID athlete, UUID plan, Instant startedAt, boolean finished) {
        jdbc.update("""
                INSERT INTO workout_sessions (id, user_id, plan_id, plan_name, started_at, finished_at)
                VALUES (?, ?, ?, 'Gambe', ?, ?)
                """, UUID.randomUUID(), athlete, plan, Timestamp.from(startedAt),
                finished ? Timestamp.from(startedAt.plus(Duration.ofHours(1))) : null);
    }
}
