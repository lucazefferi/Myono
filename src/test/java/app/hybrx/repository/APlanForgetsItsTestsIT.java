package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;

/**
 * {@link AthleteEventRepository#forgetPlanTestsFrom} su PostgreSQL (03/11, i test di un piano come date): toglie le date
 * «Test» del piano da quel giorno in poi senza un risultato, e il legame con loro; non tocca le date passate, quelle con un
 * risultato, le gare, le date di un altro piano né quelle di un altro atleta.
 */
@SpringBootTest
@RequiresDocker
class APlanForgetsItsTestsIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate transactions;
    @Autowired private AthleteEventRepository events;

    private UUID plan(UUID athlete) {
        UUID plan = UUID.randomUUID();
        jdbc.update("INSERT INTO macro_cycles (id, user_id, race_on, started_on) VALUES (?, ?, current_date + 60,"
                + " current_date - 30)", plan, athlete);
        return plan;
    }

    private UUID date(UUID athlete, UUID plan, LocalDate day, String kind) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO athlete_events (id, user_id, event_on, kind, title) VALUES (?, ?, ?, ?, ?)",
                id, athlete, day, kind, "Test dei 5 km");
        if (plan != null) {
            jdbc.update("INSERT INTO plan_events (cycle_id, event_id, user_id) VALUES (?, ?, ?)", plan, id, athlete);
        }
        return id;
    }

    @Test
    @DisplayName("via i test del piano da oggi senza risultato, e solo loro")
    void onlyThePlansTestsAheadWithoutAResult() {
        UUID athlete = ItUsers.insert(jdbc, "test-del-piano");
        UUID other = ItUsers.insert(jdbc, "test-di-un-altro");
        UUID plan = plan(athlete);
        UUID anotherPlan = plan(athlete);
        UUID theirPlan = plan(other);
        LocalDate today = LocalDate.now();

        UUID ahead = date(athlete, plan, today.plusDays(10), "TEST");
        UUID todays = date(athlete, plan, today, "TEST");
        UUID past = date(athlete, plan, today.minusDays(10), "TEST");
        UUID withAResult = date(athlete, plan, today.plusDays(3), "TEST");
        jdbc.update("INSERT INTO athlete_results (id, user_id, event_id, happened_on, duration_s) VALUES (?, ?, ?, ?, ?)",
                UUID.randomUUID(), athlete, withAResult, today.plusDays(3), 1400);
        UUID race = date(athlete, plan, today.plusDays(20), "RACE");
        UUID ofAnotherPlan = date(athlete, anotherPlan, today.plusDays(10), "TEST");
        UUID notOfAPlan = date(athlete, null, today.plusDays(10), "TEST");
        UUID theirs = date(other, theirPlan, today.plusDays(10), "TEST");

        Integer gone = transactions.execute(status -> events.forgetPlanTestsFrom(athlete, plan, today));

        assertThat(gone).isEqualTo(2);
        List<UUID> left = jdbc.queryForList("SELECT id FROM athlete_events", UUID.class);
        assertThat(left).doesNotContain(ahead, todays)
                .contains(past, withAResult, race, ofAnotherPlan, notOfAPlan, theirs);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM plan_events WHERE event_id IN (?, ?)", Integer.class,
                ahead, todays)).as("il legame se ne va con la data").isZero();
    }
}
