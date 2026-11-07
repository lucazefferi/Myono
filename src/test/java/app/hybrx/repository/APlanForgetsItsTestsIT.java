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

    @Test
    @DisplayName("i test che ci sono già stati: prima di oggi, o con un risultato; del piano, dell'atleta, e solo «Test»")
    void theTestsBehindAreThePastOnesAndTheAnswered() {
        UUID athlete = ItUsers.insert(jdbc, "test-gia-fatti");
        UUID other = ItUsers.insert(jdbc, "test-gia-fatti-altro");
        UUID plan = plan(athlete);
        UUID anotherPlan = plan(athlete);
        UUID theirPlan = plan(other);
        LocalDate today = LocalDate.now();

        UUID past = date(athlete, plan, today.minusDays(2), "TEST");
        UUID answered = date(athlete, plan, today, "TEST");
        jdbc.update("INSERT INTO athlete_results (id, user_id, event_id, happened_on, duration_s) VALUES (?, ?, ?, ?, ?)",
                UUID.randomUUID(), athlete, answered, today, 1400);
        date(athlete, plan, today.plusDays(5), "TEST");
        date(athlete, plan, today.minusDays(3), "RACE");
        date(athlete, anotherPlan, today.minusDays(2), "TEST");
        date(athlete, null, today.minusDays(2), "TEST");
        date(other, theirPlan, today.minusDays(2), "TEST");

        List<UUID> behind = events.planTestsBehind(athlete, plan, today).stream()
                .map(app.hybrx.model.AthleteEvent::getId).toList();

        assertThat(behind).containsExactlyInAnyOrder(past, answered);
    }

    /** Il test che si può sostituire con una seduta normale (07/11): suo, «Test», da oggi in poi, senza risultato. */
    @Test
    @DisplayName("un test si sostituisce se è dell'atleta, da oggi in poi e senza risultato; nient'altro")
    void anOpenTestIsTheirsAheadAndUnanswered() {
        UUID athlete = ItUsers.insert(jdbc, "test-da-sostituire");
        UUID other = ItUsers.insert(jdbc, "test-da-sostituire-altro");
        LocalDate today = LocalDate.now();
        UUID open = date(athlete, plan(athlete), today.plusDays(2), "TEST");
        UUID todays = date(athlete, null, today, "TEST");
        UUID past = date(athlete, null, today.minusDays(1), "TEST");
        UUID answered = date(athlete, null, today.plusDays(1), "TEST");
        jdbc.update("INSERT INTO athlete_results (id, user_id, event_id, happened_on, duration_s) VALUES (?, ?, ?, ?, ?)",
                UUID.randomUUID(), athlete, answered, today, 1400);
        UUID race = date(athlete, null, today.plusDays(5), "RACE");
        UUID theirs = date(other, null, today.plusDays(2), "TEST");

        assertThat(events.openTest(athlete, open, today)).isPresent();
        assertThat(events.openTest(athlete, todays, today)).as("anche quello di oggi").isPresent();
        assertThat(events.openTest(athlete, past, today)).isEmpty();
        assertThat(events.openTest(athlete, answered, today)).isEmpty();
        assertThat(events.openTest(athlete, race, today)).isEmpty();
        assertThat(events.openTest(athlete, theirs, today)).as("di un altro atleta").isEmpty();
    }
}

