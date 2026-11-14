package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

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
import app.myono.dto.KeepOffer;

/**
 * <b>Una «Palestra libera» diventa la sua scheda, su PostgreSQL</b> (14/11). Le prove con i finti dicono cosa fanno i
 * servizi; questa dice che il database lo tiene: la seduta nasce senza scheda ({@code plan_id} nullo, che la colonna
 * ammetteva già), «Salva come scheda» scrive una scheda dell'atleta con le serie di oggi, la seduta ne prende l'id e il
 * nome - due colonne che fino al 14/11 Hibernate non scriveva mai dopo la nascita ({@code updatable = false}), e una
 * mappatura che restasse così renderebbe l'adozione un cambiamento che non arriva al database, senza un errore - e
 * «Termina» chiude la palestra in programma oggi, per giorno e disciplina come ogni allenamento di palestra.
 */
@SpringBootTest
@RequiresDocker
class AFreeGymBecomesItsScheduleIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TrainingPlanService plans;
    @Autowired private WorkoutSessionService workouts;

    @Test
    @DisplayName("la seduta libera: la scheda nuova con le serie fatte, la seduta sua, e la palestra di oggi chiusa")
    void theFreeGymBecomesItsSchedule() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "free-gym");
        UUID planned = UUID.randomUUID();
        jdbc.update("INSERT INTO planned_sessions (id, user_id, sport_type, planned_on) VALUES (?, ?, 'STRENGTH', current_date)",
                planned, athlete);

        UUID session = workouts.startFree(athlete, "Palestra libera").sessionId();
        assertThat(jdbc.queryForObject("SELECT plan_id FROM workout_sessions WHERE id = ?", UUID.class, session)).isNull();
        UUID bench = workouts.addExercise(athlete, session).orElseThrow();
        UUID set = jdbc.queryForObject("SELECT id FROM workout_set_logs WHERE exercise_note_id = ?", UUID.class, bench);
        assertThat(workouts.saveExercise(athlete, session, bench,
                Map.of("reps-" + set, "8", "weight-" + set, "42,5", "rest-" + set, "90"), set, "Panca piana", null))
                .isEqualTo(WorkoutSessionService.ExerciseSave.CONCLUDED);

        KeepOffer offer = workouts.keepOffer(athlete, session).orElseThrow();
        assertThat(offer.free()).isTrue();
        TrainingPlanService.FromWorkout written = plans.createFromWorkout(athlete, "Petto e addome", offer.exercises())
                .orElseThrow();
        assertThat(workouts.becomesThePlan(athlete, session, written.planId(), written.name(), written.lines())).isTrue();
        assertThat(workouts.finish(athlete, session)).isTrue();

        Map<String, Object> row = jdbc.queryForMap("SELECT plan_id, plan_name, finished_at FROM workout_sessions WHERE id = ?",
                session);
        assertThat(row.get("plan_id")).as("la seduta è della scheda nuova").isEqualTo(written.planId());
        assertThat(row.get("plan_name")).isEqualTo("Petto e addome");
        assertThat(row.get("finished_at")).isNotNull();
        assertThat(jdbc.queryForObject("SELECT plan_exercise_id FROM workout_exercise_notes WHERE id = ?", UUID.class, bench))
                .as("la riga è della sua voce").isEqualTo(written.lines().get(bench));

        assertThat(jdbc.queryForObject("SELECT name FROM training_plans WHERE id = ? AND user_id = ?", String.class,
                written.planId(), athlete)).isEqualTo("Petto e addome");
        List<Map<String, Object>> sets = jdbc.queryForList("""
                SELECT s.reps, s.weight_kg, s.rest_seconds FROM training_plan_sets s
                JOIN training_plan_exercises e ON e.id = s.exercise_id WHERE e.plan_id = ?""", written.planId());
        assertThat(sets).as("una serie, quella fatta: «Termina» non l'ha scritta una seconda volta").hasSize(1);
        assertThat(sets.get(0).get("reps")).isEqualTo("8");
        assertThat(((java.math.BigDecimal) sets.get(0).get("weight_kg")).compareTo(new java.math.BigDecimal("42.5")))
                .isZero();

        assertThat(jdbc.queryForObject("SELECT status FROM planned_sessions WHERE id = ?", String.class, planned))
                .as("la palestra in programma oggi la chiude il suo allenamento, come una scheda").isEqualTo("DONE");
    }
}
