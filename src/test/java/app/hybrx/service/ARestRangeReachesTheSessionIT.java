package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.RequiresDocker;
import app.hybrx.dto.ScannedSchedule.ScannedExercise;
import app.hybrx.dto.ScannedSchedule.ScannedSet;

/**
 * Un recupero «90/120» dalla scheda alla seduta, sul database vero (V191, 01/11): la scheda lo tiene, la sua carta lo
 * riscrive, la seduta parte da 90 e dice «90-120», e la colonna non accetta un «fino a» più corto del recupero.
 */
@SpringBootTest
@RequiresDocker
class ARestRangeReachesTheSessionIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TrainingPlanService plans;
    @Autowired private WorkoutSessionService workouts;

    @Test
    @DisplayName("90/120 nella scheda: la carta, la seduta che parte da 90, «90-120» sopra la scatola, e il CHECK")
    void aRangeTravels() {
        UUID athlete = app.hybrx.ItUsers.insert(jdbc, "rest-range");
        UUID card = plans.createBuilderPlans(athlete, List.of(new TrainingPlanService.CoachPlanDraft("Spinta", null,
                List.of(new ScannedExercise("Panca piana", List.of(new ScannedSet("8", null, (short) 90, (short) 120)),
                        null))))).orElseThrow().ids().get(0);

        Map<String, Object> planned = jdbc.queryForMap("""
                SELECT s.id, s.rest_seconds, s.rest_up_to_seconds FROM training_plan_sets s
                  JOIN training_plan_exercises e ON e.id = s.exercise_id WHERE e.plan_id = ?""", card);
        assertThat(((Number) planned.get("rest_seconds")).intValue()).isEqualTo(90);
        assertThat(((Number) planned.get("rest_up_to_seconds")).intValue()).isEqualTo(120);
        assertThat(plans.find(athlete, card).orElseThrow().exercises().get(0).sets().get(0).restForInput())
                .isEqualTo("90/120");

        UUID session = workouts.start(athlete, card).sessionId();
        var set = workouts.find(athlete, session).orElseThrow().exercises().get(0).sets().get(0);
        assertThat(set.restSeconds()).as("il timer parte dal più corto").isEqualTo((short) 90);
        assertThat(set.plannedRestLabel()).isEqualTo("90-120");

        assertThatThrownBy(() -> jdbc.update("UPDATE training_plan_sets SET rest_up_to_seconds = 60 WHERE id = ?",
                planned.get("id"))).as("un «fino a» più corto del recupero").isInstanceOf(DataIntegrityViolationException.class);
        assertThat(jdbc.queryForObject("SELECT rest_up_to_seconds FROM training_plan_sets WHERE id = ?", Integer.class,
                planned.get("id"))).isEqualTo(120);
    }
}
