package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.dto.ScannedSchedule.ScannedExercise;
import app.myono.dto.ScannedSchedule.ScannedSet;

/**
 * <b>«Tieni il precedente» riporta giù anche il carico previsto, nel database.</b> L'aumento del coach si applica a
 * «Esegui», prima che la serie sia scritta, e porta su il previsto e il fatto. Rifiutarlo li riportava giù solo in
 * memoria: {@code planned_weight_kg} era {@code updatable = false}, e Hibernate toglie una colonna così dall'UPDATE
 * senza dire niente. La serie restava con 60 fatti contro 62,5 previsti: accesa come scostata, «Rimetti» la riportava a
 * 62,5, e l'avviso del dolore la leggeva come già alleggerita (sospetto del piano del dolore, 06/10; verificato il 06/10).
 */
@SpringBootTest
@RequiresDocker
class ADeclinedRaiseIsWrittenIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TrainingPlanService plans;
    @Autowired private WorkoutSessionService workouts;

    @Test
    @DisplayName("dopo «Tieni il precedente» il previsto e il fatto tornano a 60 anche nel database")
    void theDeclineReachesThePlannedLoad() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "declined-raise");
        UUID card = plans.createBuilderPlans(athlete, List.of(new TrainingPlanService.CoachPlanDraft("Spinta", null,
                List.of(new ScannedExercise("Panca piana", List.of(new ScannedSet("8", null, null)), null)))))
                .orElseThrow().ids().get(0);
        // Una scheda del coach nasce senza kg: i 60 e l'aumento che l'ultima seduta ha lasciato pronto si scrivono qui.
        jdbc.update("UPDATE training_plan_sets SET weight_kg = 60 WHERE exercise_id IN"
                + " (SELECT id FROM training_plan_exercises WHERE plan_id = ?)", card);
        jdbc.update("UPDATE training_plan_exercises SET coach_raise_step_kg = 2.5 WHERE plan_id = ?", card);

        UUID session = workouts.start(athlete, card).sessionId();
        UUID exercise = jdbc.queryForObject("SELECT id FROM workout_exercise_notes WHERE session_id = ?", UUID.class,
                session);
        assertThat(set(exercise).get("planned_weight_kg")).as("l'aumento a «Esegui»")
                .satisfies(kg -> assertThat((BigDecimal) kg).isEqualByComparingTo("62.5"));

        workouts.declineRaise(athlete, session, exercise);

        Map<String, Object> set = set(exercise);
        assertThat((BigDecimal) set.get("weight_kg")).as("il carico fatto").isEqualByComparingTo("60");
        assertThat((BigDecimal) set.get("planned_weight_kg")).as("il carico previsto").isEqualByComparingTo("60");
    }

    private Map<String, Object> set(UUID exercise) {
        return jdbc.queryForMap("SELECT weight_kg, planned_weight_kg FROM workout_set_logs WHERE exercise_note_id = ?",
                exercise);
    }
}
