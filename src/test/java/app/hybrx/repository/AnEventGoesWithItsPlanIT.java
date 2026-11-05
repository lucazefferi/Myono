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
 * {@link AthleteEventRepository#goingWithThePlan} su PostgreSQL (05/11, Luca: «eliminando un piano si deve chiedere se eliminare
 * anche gli eventi correlati»): le date che se ne andrebbero con il piano sono le sue, da oggi in poi, senza un risultato, e
 * legate a lui solo - di ogni tipo, gare comprese. Non quelle passate, quelle con un risultato, quelle che prepara anche un altro
 * piano, quelle di nessun piano né quelle di un altro atleta.
 */
@SpringBootTest
@RequiresDocker
class AnEventGoesWithItsPlanIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private AthleteEventRepository events;

    private UUID plan(UUID athlete) {
        UUID plan = UUID.randomUUID();
        jdbc.update("INSERT INTO macro_cycles (id, user_id, race_on, started_on) VALUES (?, ?, current_date + 60,"
                + " current_date - 30)", plan, athlete);
        return plan;
    }

    private UUID date(UUID athlete, LocalDate day, String kind, UUID... plans) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO athlete_events (id, user_id, event_on, kind, title) VALUES (?, ?, ?, ?, ?)",
                id, athlete, day, kind, "Test di forza");
        for (UUID plan : plans) {
            jdbc.update("INSERT INTO plan_events (cycle_id, event_id, user_id) VALUES (?, ?, ?)", plan, id, athlete);
        }
        return id;
    }

    @Test
    @DisplayName("del piano e di nessun altro, da oggi, senza risultato: test e gare; il resto resta")
    void onlyTheDatesOfThisPlanAlone() {
        UUID athlete = ItUsers.insert(jdbc, "eventi-del-piano");
        UUID other = ItUsers.insert(jdbc, "eventi-di-un-altro");
        UUID plan = plan(athlete);
        UUID anotherPlan = plan(athlete);
        UUID theirPlan = plan(other);
        LocalDate today = LocalDate.now();

        UUID todays = date(athlete, today, "TEST", plan);
        UUID race = date(athlete, today.plusDays(40), "RACE", plan);
        UUID past = date(athlete, today.minusDays(3), "TEST", plan);
        UUID answered = date(athlete, today.plusDays(2), "TEST", plan);
        jdbc.update("INSERT INTO athlete_results (id, user_id, event_id, happened_on, duration_s) VALUES (?, ?, ?, ?, ?)",
                UUID.randomUUID(), athlete, answered, today.plusDays(2), 1400);
        UUID shared = date(athlete, today.plusDays(10), "TEST", plan, anotherPlan);
        UUID ofAnotherPlan = date(athlete, today.plusDays(10), "TEST", anotherPlan);
        UUID ofNoPlan = date(athlete, today.plusDays(10), "TEST");
        UUID theirs = date(other, today.plusDays(10), "TEST", theirPlan);

        List<UUID> going = events.goingWithThePlan(athlete, plan, today).stream()
                .map(app.hybrx.model.AthleteEvent::getId).toList();

        assertThat(going).containsExactly(todays, race);
        assertThat(going).doesNotContain(past, answered, shared, ofAnotherPlan, ofNoPlan, theirs);
        assertThat(events.goingWithThePlan(other, plan, today)).as("il piano di un altro atleta non dice niente").isEmpty();
    }
}
