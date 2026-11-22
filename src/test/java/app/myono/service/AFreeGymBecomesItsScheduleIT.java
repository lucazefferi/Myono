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
 * nome con un {@code UPDATE} suo ({@code WorkoutSessionRepository.adoptPlan}: le due colonne restano
 * {@code updatable = false}), e «Termina» chiude la palestra in programma oggi, per giorno e disciplina come ogni
 * allenamento di palestra. E l'adozione non la toglie un altro gesto sulla stessa riga: una nota salvata nello stesso
 * istante riscriveva la seduta com'era quando l'aveva letta, scheda nulla compresa (la revisione del 14/11).
 */
@SpringBootTest
@RequiresDocker
class AFreeGymBecomesItsScheduleIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TrainingPlanService plans;
    @Autowired private WorkoutSessionService workouts;
    @Autowired private org.springframework.transaction.support.TransactionTemplate transactions;
    @Autowired private app.myono.repository.WorkoutSessionRepository sessions;
    @Autowired private AthleteClock clock;

    @Test
    @DisplayName("una nota salvata mentre la seduta diventa la scheda non le toglie la scheda")
    void aNoteDoesNotUndoTheAdoption() throws Exception {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "free-gym-note");
        UUID session = workouts.startFree(athlete, "Palestra libera").sessionId();
        UUID plan = plans.createFromWorkout(athlete, "Petto", List.of()).orElseThrow().planId();

        java.util.concurrent.CountDownLatch noteRead = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch adopted = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.ExecutorService note = java.util.concurrent.Executors.newSingleThreadExecutor();
        try {
            java.util.concurrent.Future<?> saving = note.submit(() -> transactions.executeWithoutResult(status -> {
                sessions.findByIdAndUserId(session, athlete).orElseThrow().updateNotes("pesante");
                noteRead.countDown();
                await(adopted);
            }));
            await(noteRead);
            assertThat(workouts.becomesThePlan(athlete, session, plan, "Petto", Map.of())).isTrue();
            adopted.countDown();
            saving.get(10, java.util.concurrent.TimeUnit.SECONDS);
        } finally {
            note.shutdownNow();
        }

        Map<String, Object> row = jdbc.queryForMap("SELECT plan_id, plan_name, notes FROM workout_sessions WHERE id = ?",
                session);
        assertThat(row.get("plan_id")).as("la scheda").isEqualTo(plan);
        assertThat(row.get("plan_name")).isEqualTo("Petto");
        assertThat(row.get("notes")).as("e la nota").isEqualTo("pesante");
        assertThat(workouts.becomesThePlan(athlete, session, plan, "Petto", Map.of()))
                .as("un secondo invio non adotta di nuovo").isFalse();
    }

    private static void await(java.util.concurrent.CountDownLatch latch) {
        try {
            assertThat(latch.await(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("la seduta libera: la scheda nuova con le serie fatte, la seduta sua, e la palestra di oggi chiusa")
    void theFreeGymBecomesItsSchedule() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "free-gym");
        UUID planned = UUID.randomUUID();
        // «Oggi» è quello dell'atleta (AthleteClock: il suo fuso, o Roma), lo stesso che l'app usa per chiudere la seduta, e
        // non il current_date del database, che è in UTC: fra mezzanotte e l'una di Roma erano due giorni, e la prova
        // diventava rossa su qualunque commit (21/11, 00:21).
        jdbc.update("INSERT INTO planned_sessions (id, user_id, sport_type, planned_on) VALUES (?, ?, 'STRENGTH', ?)",
                planned, athlete, java.sql.Date.valueOf(clock.today(athlete)));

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
