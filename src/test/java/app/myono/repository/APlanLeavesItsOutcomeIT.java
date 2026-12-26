package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;

/**
 * {@link PlanOutcomeRepository} on PostgreSQL (26/12, DA-FARE §134 A): the night writes the outcome of a finished or left
 * plan once, counted from its own sessions and workouts, its linked race, the tests from 60 days before the start, and the
 * pains and injuries of its weeks; never an open or merged plan, never another athlete's rows. A plan about to be deleted
 * gets its outcome first, as {@code DELETED} ending today when it was still open.
 */
@SpringBootTest
@RequiresDocker
class APlanLeavesItsOutcomeIT extends DatabaseIntegrationTestBase {

    private static final int FRESH = 60;

    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlanOutcomeRepository outcomes;

    private final LocalDate today = LocalDate.now(ZoneId.of("Europe/Rome"));

    private UUID plan(UUID athlete, String status, LocalDate start, LocalDate end) {
        UUID plan = UUID.randomUUID();
        jdbc.update("INSERT INTO macro_cycles (id, user_id, race_on, started_on, status, discipline, target_time_seconds,"
                + " days_per_week) VALUES (?, ?, ?, ?, ?, 'RUNNING', 3600, 3)", plan, athlete, end, start, status);
        return plan;
    }

    private void session(UUID athlete, UUID plan, LocalDate on, String status, Integer minutes, Integer metres) {
        UUID activity = null;
        if (minutes != null) {
            activity = UUID.randomUUID();
            jdbc.update("INSERT INTO activities (id, user_id, start_time, sport_type, duration_s, distance_m, training_load)"
                    + " VALUES (?, ?, now(), 'RUNNING', ?, ?, 50)", activity, athlete, minutes * 60, metres);
        }
        jdbc.update("INSERT INTO planned_sessions (id, user_id, sport_type, planned_on, status, macro_cycle_id,"
                + " done_activity_id) VALUES (?, ?, 'RUNNING', ?, ?, ?, ?)", UUID.randomUUID(), athlete, on, status, plan,
                activity);
    }

    private UUID event(UUID athlete, UUID plan, LocalDate on, String kind) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO athlete_events (id, user_id, event_on, kind, title) VALUES (?, ?, ?, ?, ?)",
                id, athlete, on, kind, kind.equals("RACE") ? "Mezza" : "Test dei 5 km");
        if (plan != null) {
            jdbc.update("INSERT INTO plan_events (cycle_id, event_id, user_id) VALUES (?, ?, ?)", plan, id, athlete);
        }
        return id;
    }

    private void result(UUID athlete, UUID event, LocalDate on, int seconds) {
        jdbc.update("INSERT INTO athlete_results (id, user_id, event_id, happened_on, sport, duration_s, distance_m)"
                + " VALUES (?, ?, ?, ?, 'RUNNING', ?, 5000)", UUID.randomUUID(), athlete, event, on, seconds);
    }

    private Map<String, Object> outcomeOf(UUID plan) {
        return jdbc.queryForMap("SELECT * FROM plan_outcomes WHERE plan_id = ?", plan);
    }

    private int outcomesOf(UUID athlete) {
        return jdbc.queryForObject("SELECT count(*) FROM plan_outcomes WHERE user_id = ?", Integer.class, athlete);
    }

    @Test
    @DisplayName("la notte: un piano finito ha il suo esito, contato dalle sue righe, una volta sola")
    void theNightCountsAFinishedPlan() {
        UUID athlete = ItUsers.insert(jdbc, "esito-finito");
        UUID other = ItUsers.insert(jdbc, "esito-altro");
        LocalDate start = today.minusDays(60);
        LocalDate end = today.minusDays(5);
        UUID plan = plan(athlete, "FINISHED", start, end);

        session(athlete, plan, start.plusDays(1), "DONE", 40, 8000);
        session(athlete, plan, start.plusDays(3), "DONE", 50, 10000);
        session(athlete, plan, start.plusDays(5), "SKIPPED", null, null);
        session(athlete, plan, start.plusDays(7), "PLANNED", null, null);
        session(athlete, null, start.plusDays(2), "DONE", 30, 5000);

        UUID race = event(athlete, plan, end, "RACE");
        result(athlete, race, end, 3550);
        result(athlete, event(athlete, null, start.minusDays(10), "TEST"), start.minusDays(10), 1500);
        result(athlete, event(athlete, null, end.minusDays(14), "TEST"), end.minusDays(14), 1440);
        result(athlete, event(athlete, null, start.minusDays(FRESH + 5), "TEST"), start.minusDays(FRESH + 5), 1600);
        result(other, event(other, null, start.plusDays(10), "TEST"), start.plusDays(10), 1300);

        jdbc.update("INSERT INTO pain_reports (id, user_id, area, side, intensity, started_on) VALUES (?, ?, 'KNEE', 'LEFT',"
                + " 4, ?)", UUID.randomUUID(), athlete, start.plusDays(20));
        jdbc.update("INSERT INTO pain_reports (id, user_id, area, side, intensity, started_on) VALUES (?, ?, 'CALF', 'RIGHT',"
                + " 3, ?)", UUID.randomUUID(), athlete, start.minusDays(30));
        jdbc.update("INSERT INTO pains_passed (user_id, area, side, passed_at) VALUES (?, 'HIP', 'BOTH', ?)", athlete,
                java.sql.Timestamp.valueOf(start.plusDays(30).atTime(12, 0)));
        jdbc.update("INSERT INTO athlete_injuries (id, user_id, name, started_on) VALUES (?, ?, 'Tendinite', ?)",
                UUID.randomUUID(), athlete, start.plusDays(40));
        jdbc.update("INSERT INTO athlete_injuries (id, user_id, name, started_on) VALUES (?, ?, 'Distorsione', ?)",
                UUID.randomUUID(), other, start.plusDays(40));

        assertThat(outcomes.writeTheEnded(FRESH)).isGreaterThanOrEqualTo(1);
        Map<String, Object> row = outcomeOf(plan);
        assertThat(row.get("user_id")).isEqualTo(athlete);
        assertThat(row.get("ending")).isEqualTo("FINISHED");
        assertThat(row.get("ended_on")).isEqualTo(java.sql.Date.valueOf(end));
        assertThat(((Number) row.get("weeks")).intValue()).isEqualTo(8);
        assertThat(((Number) row.get("sessions_due")).intValue()).as("le sedute del piano, non quella scritta a mano")
                .isEqualTo(4);
        assertThat(((Number) row.get("sessions_done")).intValue()).isEqualTo(2);
        assertThat(((Number) row.get("sessions_skipped")).intValue()).isEqualTo(1);
        assertThat(((Number) row.get("done_minutes")).intValue()).isEqualTo(90);
        assertThat((BigDecimal) row.get("done_km")).isEqualByComparingTo("18.0");
        assertThat((BigDecimal) row.get("done_load")).isEqualByComparingTo("100.0");
        assertThat(row.get("target_time_s")).isEqualTo(3600);
        assertThat(row.get("race_time_s")).as("la gara collegata").isEqualTo(3550);
        assertThat(row.get("tests").toString()).as("il prima e il dopo, non il test troppo vecchio né quello di un altro")
                .contains("1500").contains("1440").doesNotContain("1600").doesNotContain("1300");
        assertThat(row.get("tests").toString().indexOf("1500")).isLessThan(row.get("tests").toString().indexOf("1440"));
        assertThat(((Number) row.get("pains_open")).intValue()).as("il ginocchio, non il polpaccio di prima").isEqualTo(1);
        assertThat(((Number) row.get("pains_passed")).intValue()).isEqualTo(1);
        assertThat(((Number) row.get("injuries_started")).intValue()).isEqualTo(1);

        assertThat(outcomes.writeTheEnded(FRESH)).as("la seconda notte non riscrive").isZero();
        assertThat(outcomesOf(athlete)).isEqualTo(1);
        assertThat(outcomesOf(other)).as("niente per chi non ha piani chiusi").isZero();
    }

    @Test
    @DisplayName("la notte lascia stare un piano aperto o fuso; lasciato a metà finisce il giorno in cui è stato chiuso")
    void theNightLeavesOpenAndMergedPlans() {
        UUID athlete = ItUsers.insert(jdbc, "esito-aperti");
        UUID open = plan(athlete, "ACTIVE", today.minusDays(20), today.plusDays(40));
        UUID paused = plan(athlete, "PAUSED", today.minusDays(20), today.plusDays(40));
        UUID merged = plan(athlete, "MERGED", today.minusDays(20), today.plusDays(40));
        UUID left = plan(athlete, "ABANDONED", today.minusDays(20), today.plusDays(40));

        outcomes.writeTheEnded(FRESH);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM plan_outcomes WHERE plan_id IN (?, ?, ?)", Integer.class,
                open, paused, merged)).isZero();
        Map<String, Object> row = outcomeOf(left);
        assertThat(row.get("ending")).isEqualTo("ABANDONED");
        assertThat(row.get("ended_on")).as("chiuso oggi, prima della sua fine").isEqualTo(java.sql.Date.valueOf(today));
        assertThat(((Number) row.get("weeks")).intValue()).isEqualTo(3);
    }

    @Test
    @DisplayName("prima di eliminare: un piano aperto diventa DELETED di oggi, una volta sola, e solo per il suo atleta")
    void aDeletedPlanLeavesItsOutcomeFirst() {
        UUID athlete = ItUsers.insert(jdbc, "esito-eliminato");
        UUID other = ItUsers.insert(jdbc, "esito-eliminato-altro");
        UUID plan = plan(athlete, "ACTIVE", today.minusDays(13), today.plusDays(30));
        session(athlete, plan, today.minusDays(10), "DONE", 45, 9000);
        session(athlete, plan, today.plusDays(2), "PLANNED", null, null);
        UUID merged = plan(athlete, "MERGED", today.minusDays(13), today.plusDays(30));

        assertThat(outcomes.writeBeforeDeleting(other, plan, today, FRESH)).as("il piano di un altro").isZero();
        assertThat(outcomes.writeBeforeDeleting(athlete, merged, today, FRESH)).as("un piano fuso").isZero();
        assertThat(outcomes.writeBeforeDeleting(athlete, plan, today, FRESH)).isEqualTo(1);
        assertThat(outcomes.writeBeforeDeleting(athlete, plan, today, FRESH)).as("la seconda volta niente").isZero();

        Map<String, Object> row = outcomeOf(plan);
        assertThat(row.get("ending")).isEqualTo("DELETED");
        assertThat(row.get("ended_on")).isEqualTo(java.sql.Date.valueOf(today));
        assertThat(((Number) row.get("sessions_due")).intValue()).as("fino a oggi, non quella di dopodomani").isEqualTo(1);
        assertThat(((Number) row.get("sessions_done")).intValue()).isEqualTo(1);
        assertThat(((Number) row.get("weeks")).intValue()).isEqualTo(2);

        jdbc.update("DELETE FROM macro_cycles WHERE id = ?", plan);
        assertThat(outcomeOf(plan).get("ending")).as("l'esito resta dopo il piano").isEqualTo("DELETED");
    }
}
