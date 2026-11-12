package app.myono.repository;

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

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.dto.PlanLastDone;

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

    /**
     * Le sedute finite di un giorno, per «un giorno letto da dentro» del coach (07/11): quelle cominciate fra i due istanti,
     * la prima prima; non l'aperta, non quella del giorno prima, non quella del vicino.
     */
    @Test
    @DisplayName("le sedute finite fra due istanti, la prima prima: non l'aperta, non fuori, non del vicino")
    void theFinishedOnesOfADay() {
        UUID athlete = ItUsers.insert(jdbc, "giorno-dentro");
        UUID neighbour = ItUsers.insert(jdbc, "giorno-dentro-vicino");
        Instant morning = Instant.parse("2026-10-15T06:00:00Z");
        session(athlete, null, morning.plus(Duration.ofHours(10)), true);
        session(athlete, null, morning.plus(Duration.ofHours(2)), true);
        session(athlete, null, morning.plus(Duration.ofHours(12)), false);
        session(athlete, null, morning.minus(Duration.ofHours(10)), true);
        session(neighbour, null, morning.plus(Duration.ofHours(3)), true);

        assertThat(sessions.findByUserIdAndFinishedAtIsNotNullAndStartedAtBetweenOrderByStartedAtAsc(athlete, morning,
                morning.plus(Duration.ofDays(1)))).extracting(s -> s.getStartedAt())
                .containsExactly(morning.plus(Duration.ofHours(2)), morning.plus(Duration.ofHours(10)));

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
