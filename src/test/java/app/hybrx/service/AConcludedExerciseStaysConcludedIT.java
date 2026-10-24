package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.RequiresDocker;
import app.hybrx.dto.ScannedSchedule.ScannedExercise;
import app.hybrx.dto.ScannedSchedule.ScannedSet;

/**
 * <b>Un esercizio concluso, sul database vero</b> (V169, 21/10; dal 24/10 dalla spunta dell'ultima serie): la colonna si
 * scrive nella transazione della spunta, la seduta riletta lo dice, e un salvataggio che arriva dopo - da una pagina
 * rimasta aperta - non scrive niente sulla riga di una serie.
 */
@SpringBootTest
@RequiresDocker
class AConcludedExerciseStaysConcludedIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TrainingPlanService plans;
    @Autowired private WorkoutSessionService workouts;

    @Test
    @DisplayName("concluso resta concluso, e i numeri scritti dopo non entrano")
    void concludedStaysConcluded() {
        UUID athlete = app.hybrx.ItUsers.insert(jdbc, "concluded");
        UUID card = plans.createBuilderPlans(athlete, List.of(new TrainingPlanService.CoachPlanDraft("Spinta", null,
                List.of(new ScannedExercise("Panca piana", List.of(new ScannedSet("8", new java.math.BigDecimal("60"), null)), null),
                        new ScannedExercise("Rematore", List.of(new ScannedSet("10", new java.math.BigDecimal("40"), null)), null)))))
                .orElseThrow().ids().get(0);
        UUID session = workouts.start(athlete, card).sessionId();
        var exercises = workouts.find(athlete, session).orElseThrow().exercises();
        UUID bench = exercises.get(0).id();
        UUID set = exercises.get(0).sets().get(0).id();

        assertThat(workouts.saveExercise(athlete, session, bench, Map.of("weight-" + set, "62,5"), null, null, null))
                .isEqualTo(WorkoutSessionService.ExerciseSave.SAVED);
        assertThat(workouts.saveExercise(athlete, session, bench, Map.of(), set, null, null))
                .as("la spunta dell'unica serie conclude").isEqualTo(WorkoutSessionService.ExerciseSave.CONCLUDED);
        assertThat(workouts.nextToOpen(athlete, session, bench)).contains(exercises.get(1).id());

        assertThat(jdbc.queryForObject("SELECT concluded_at IS NOT NULL FROM workout_exercise_notes WHERE id = ?",
                Boolean.class, bench)).isTrue();
        assertThat(workouts.find(athlete, session).orElseThrow().exercises().get(0).concluded()).isTrue();

        assertThat(workouts.saveExercise(athlete, session, bench, Map.of("weight-" + set, "100"), set, null, null))
                .isEqualTo(WorkoutSessionService.ExerciseSave.NOT_OPEN);
        Map<String, Object> row = jdbc.queryForMap("SELECT weight_kg, completed FROM workout_set_logs WHERE id = ?", set);
        assertThat((java.math.BigDecimal) row.get("weight_kg")).isEqualByComparingTo("62.5");
        assertThat(row.get("completed")).as("la spunta che ha concluso resta: quella dopo non arriva").isEqualTo(true);
    }
}
