package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.dto.RunSteps;
import app.myono.dto.UniformBlocks;
import app.myono.model.SportType;
import app.myono.model.TrainingPlan;
import app.myono.repository.TrainingPlanRepository;

/**
 * Le ripetute dal vivo salvate sul database vero (lotto 2, 12/10): la seduta con i blocchi della scheda e i numeri del
 * telefono serie per serie (V160, {@code from_phone}), e un allenamento dello storico con i km del GPS e il nome della
 * scheda. I {@code CHECK} di V154 tengono anche quello che il telefono manda.
 */
@SpringBootTest
@RequiresDocker
class LiveIntervalsAreInTheHistoryIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private LiveWorkoutService live;
    @Autowired private TrainingPlanRepository plans;
    @Autowired private TransactionTemplate transactions;

    private UUID athlete;

    @BeforeEach
    void anAthlete() {
        athlete = ItUsers.insert(jdbc, "intervals-" + UUID.randomUUID());
    }

    @Test
    @DisplayName("la seduta ha le serie della scheda con i numeri del telefono, e lo storico i km e il nome della scheda")
    void theSetsAndTheHistory() {
        TrainingPlan plan = transactions.execute(status -> plans.save(UniformBlocks.fourByThousand(athlete,
                SportType.RUNNING)));
        String print = transactions.execute(status -> RunSteps.of(plans.findByIdAndUserId(plan.getId(), athlete)
                .orElseThrow()).orElseThrow().print());
        Instant start = Instant.now().minus(60, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);
        LiveWorkoutService.LiveRun run = new LiveWorkoutService.LiveRun(UUID.randomUUID(), SportType.RUNNING, start,
                start.plusSeconds(3000), 3000, 8_100, 0, Instant.now(), false);
        List<LiveWorkoutService.StepMeasure> steps = List.of(new LiveWorkoutService.StepMeasure(708, 2003, null),
                new LiveWorkoutService.StepMeasure(276, 1001, 90), new LiveWorkoutService.StepMeasure(274, 998, 90),
                new LiveWorkoutService.StepMeasure(279, 1002, 94), new LiveWorkoutService.StepMeasure(271, 1000, null),
                new LiveWorkoutService.StepMeasure(null, null, null));

        LiveWorkoutService.Saved saved = live.saveIntervals(athlete,
                new LiveWorkoutService.IntervalsRun(run, plan.getId(), print, steps), Instant.now(), Locale.ITALIAN);

        assertThat(saved.ok()).isTrue();
        List<Map<String, Object>> reps = jdbc.queryForList("""
                SELECT r.time_s, r.distance_m, r.recovery_s, r.completed, r.from_phone, r.plan_distance_m
                  FROM workout_block_reps r JOIN workout_blocks b ON b.id = r.block_id
                 WHERE b.session_id = ? ORDER BY b.position, r.position""", saved.sessionId());
        assertThat(reps).hasSize(6);
        assertThat(reps).extracting(row -> row.get("time_s")).containsExactly(708, 276, 274, 279, 271, null);
        assertThat(reps).extracting(row -> row.get("recovery_s")).containsExactly(null, 90, 90, 94, null, null);
        assertThat(reps).extracting(row -> row.get("from_phone")).containsExactly(true, true, true, true, true, false);
        assertThat(reps).extracting(row -> row.get("completed")).containsExactly(true, true, true, true, true, false);
        assertThat(reps.get(1).get("plan_distance_m")).isEqualTo(1000);

        Map<String, Object> session = jdbc.queryForMap(
                "SELECT plan_id, plan_name, distance_m, moving_s, finished_at FROM workout_sessions WHERE id = ?",
                saved.sessionId());
        assertThat(session.get("plan_id")).isEqualTo(plan.getId());
        assertThat(session.get("plan_name")).isEqualTo("4 × 1.000 m");
        assertThat(session.get("distance_m")).isEqualTo(8_100);
        Map<String, Object> workout = jdbc.queryForMap(
                "SELECT sport_type, distance_m, moving_time_s, title FROM activities WHERE user_id = ?", athlete);
        assertThat(workout.get("sport_type")).isEqualTo("RUNNING");
        assertThat(((Number) workout.get("distance_m")).intValue()).isEqualTo(8_100);
        assertThat(workout.get("title")).as("lo storico ha il nome della scheda").isEqualTo("4 × 1.000 m");

        assertThat(live.saveIntervals(athlete, new LiveWorkoutService.IntervalsRun(run, plan.getId(), print, steps),
                Instant.now(), Locale.ITALIAN).sessionId()).as("un secondo «Salva» ritrova la stessa seduta")
                .isEqualTo(saved.sessionId());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM workout_sessions WHERE user_id = ?", Integer.class, athlete))
                .isEqualTo(1);
    }
}
