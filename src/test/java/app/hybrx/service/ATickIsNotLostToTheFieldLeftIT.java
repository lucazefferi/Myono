package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * La spunta toccata col carico ancora nel campo resta nel database.
 *
 * <p><b>26/09, la spunta persa.</b> Scrivo il carico e tocco subito la spunta senza uscire dal campo:
 * partono due salvataggi della stessa carta nello stesso millisecondo, l'uscita dal campo e la
 * spunta, e tutti e due rispondono 200. A schermo la serie era spuntata e il recupero partiva, nel
 * database restava non fatta: 7 prove su 30 a 390 e 11 su 30 a 360, col dito. Il salvataggio del campo
 * leggeva la serie prima che la spunta fosse scritta, e la riscriveva intera un attimo dopo, con la
 * spunta com'era quando l'aveva letta. Il verso opposto uguale: la spunta tolta tornava.
 *
 * <p>Qui le due richieste intrecciate davvero, sul servizio vero e su PostgreSQL: il salvataggio del
 * campo legge e scrive nella sua transazione, la spunta si salva tutta, poi il campo chiude la sua.
 */
@SpringBootTest
@RequiresDocker
class ATickIsNotLostToTheFieldLeftIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate transactions;
    @Autowired private WorkoutSessionService sessions;

    @Test
    @DisplayName("la spunta scritta mentre l'uscita dal campo e' a meta' resta spuntata")
    void theTickSurvives() throws Exception {
        Workout workout = aWorkout(false);

        boolean ticked = raceTheFieldAgainstTheTick(workout);

        assertThat(ticked).as("la serie nel database, dopo i due salvataggi").isTrue();
        assertThat(weightOf(workout)).as("e il carico scritto").isEqualTo("62.50");
    }

    @Test
    @DisplayName("e la spunta tolta nello stesso modo resta tolta")
    void theUntickSurvives() throws Exception {
        Workout workout = aWorkout(true);

        boolean ticked = raceTheFieldAgainstTheTick(workout);

        assertThat(ticked).as("la serie nel database, dopo i due salvataggi").isFalse();
        assertThat(weightOf(workout)).as("e il carico scritto").isEqualTo("62.50");
    }

    /**
     * L'uscita dal campo legge la serie e la cambia; la spunta si salva e chiude; l'uscita dal campo
     * chiude dopo. Le due richieste portano lo stesso modulo, come nel browser: la spunta e' un invio
     * dello stesso modulo, e il campo lasciato manda il modulo intero ({@code hx-include}).
     *
     * @return se la serie e' spuntata nel database alla fine
     */
    private boolean raceTheFieldAgainstTheTick(Workout workout) throws Exception {
        Map<String, String> form = Map.of(
                "reps-" + workout.set, "8", "weight-" + workout.set, "62,5", "rest-" + workout.set, "90",
                "reps-" + workout.second, "8", "weight-" + workout.second, "60", "rest-" + workout.second, "90");
        CountDownLatch fieldRead = new CountDownLatch(1);
        CountDownLatch tickSaved = new CountDownLatch(1);
        ExecutorService field = Executors.newSingleThreadExecutor();
        try {
            Future<WorkoutSessionService.ExerciseSave> leftTheField = field.submit(() ->
                    transactions.execute(status -> {
                        var saved = sessions.saveExercise(workout.athlete, workout.session,
                                workout.exercise, form, null, null, null);
                        fieldRead.countDown();
                        await(tickSaved);
                        return saved;
                    }));
            await(fieldRead);

            assertThat(sessions.saveExercise(workout.athlete, workout.session, workout.exercise, form,
                    workout.set, null, null)).isEqualTo(WorkoutSessionService.ExerciseSave.SAVED);
            tickSaved.countDown();
            assertThat(leftTheField.get(10, TimeUnit.SECONDS))
                    .isEqualTo(WorkoutSessionService.ExerciseSave.SAVED);
        } finally {
            field.shutdownNow();
        }
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT completed FROM workout_set_logs WHERE id = ?", Boolean.class, workout.set));
    }

    private record Workout(UUID athlete, UUID session, UUID exercise, UUID set, UUID second) {
    }

    /**
     * Una seduta aperta, un esercizio, una serie da 8 × 60 kg, spuntata o no, e una seconda non spuntata: dal 24/10 la
     * spunta che completa le serie conclude l'esercizio ({@code CONCLUDED}), e qui si guarda la gara fra il campo e la
     * spunta, non la conclusione.
     */
    private Workout aWorkout(boolean ticked) {
        UUID athlete = ItUsers.insert(jdbc, "spunta");
        UUID session = UUID.randomUUID();
        UUID exercise = UUID.randomUUID();
        UUID set = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        jdbc.update("INSERT INTO workout_sessions (id, user_id, plan_name, started_at) VALUES (?, ?, 'Forza', now())",
                session, athlete);
        jdbc.update("INSERT INTO workout_exercise_notes (id, session_id, position, exercise_name) VALUES (?, ?, 1, 'Squat')",
                exercise, session);
        jdbc.update("""
                INSERT INTO workout_set_logs (id, exercise_note_id, position, reps, weight_kg, rest_seconds,
                                              completed, completed_at)
                VALUES (?, ?, 1, '8', 60, 90, ?, CASE WHEN ? THEN now() END)
                """, set, exercise, ticked, ticked);
        jdbc.update("""
                INSERT INTO workout_set_logs (id, exercise_note_id, position, reps, weight_kg, rest_seconds, completed)
                VALUES (?, ?, 2, '8', 60, 90, false)
                """, second, exercise);
        return new Workout(athlete, session, exercise, set, second);
    }

    private String weightOf(Workout workout) {
        return jdbc.queryForObject("SELECT weight_kg::text FROM workout_set_logs WHERE id = ?",
                String.class, workout.set);
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
