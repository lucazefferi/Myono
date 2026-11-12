package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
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

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.dto.ScannedSchedule.ScannedExercise;
import app.myono.dto.ScannedSchedule.ScannedSet;
import app.myono.model.WorkoutExerciseLog;
import app.myono.repository.WorkoutSessionRepository;

/**
 * <b>Due gesti del tracker sulla stessa riga non si cancellano a vicenda</b>: la riga di un esercizio della seduta la
 * scrivono il salvataggio dei campi, che porta l'esercizio intero, e gesti che ne scrivono una colonna sola - qui la
 * spunta «Memorizza per prossime sedute». Senza {@code @DynamicUpdate} su {@code WorkoutExerciseLog} un salvataggio
 * cominciato prima della spunta e finito dopo la rimetteva com'era quando l'aveva letta: tolta. Era la prova di
 * «Collega al catalogo» contro il tracker (scan del ramo, 05/10); «Collega» non c'è più dal 05/10, e la stessa
 * garanzia sta sui gesti che restano. Le due transazioni intrecciate davvero, su PostgreSQL: il tracker legge, la
 * spunta si salva tutta, poi il tracker chiude.
 */
@SpringBootTest
@RequiresDocker
class TwoGesturesOnAWorkoutRowIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TrainingPlanService plans;
    @Autowired private WorkoutSessionService workouts;
    @Autowired private TransactionTemplate transactions;
    @Autowired private WorkoutSessionRepository sessions;

    @Test
    @DisplayName("un salvataggio del tracker a metà non toglie la spunta «Memorizza» appena messa")
    void theSaveDoesNotUndoTheTick() throws Exception {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "two-gestures");
        UUID card = plans.createBuilderPlans(athlete, List.of(new TrainingPlanService.CoachPlanDraft("Spinta", null,
                List.of(new ScannedExercise("Panca piana", List.of(new ScannedSet("8", null, null)), null)))))
                .orElseThrow().ids().get(0);
        UUID session = workouts.start(athlete, card).sessionId();
        UUID added = workouts.addExercise(athlete, session).orElseThrow();

        CountDownLatch trackerRead = new CountDownLatch(1);
        CountDownLatch tickSaved = new CountDownLatch(1);
        ExecutorService tracker = Executors.newSingleThreadExecutor();
        try {
            Future<?> saving = tracker.submit(() -> transactions.executeWithoutResult(status -> {
                WorkoutExerciseLog exercise = sessions.findByIdAndUserId(session, athlete).orElseThrow()
                        .exercise(added).orElseThrow();
                exercise.updateNote("pesante");
                trackerRead.countDown();
                await(tickSaved);
            }));
            await(trackerRead);
            workouts.keepInPlan(athlete, session, added, true);
            tickSaved.countDown();
            saving.get(10, TimeUnit.SECONDS);
        } finally {
            tracker.shutdownNow();
        }

        Map<String, Object> row = jdbc.queryForMap("SELECT keep_in_plan, note FROM workout_exercise_notes WHERE id = ?",
                added);
        assertThat(row.get("keep_in_plan")).as("la spunta").isEqualTo(true);
        assertThat(row.get("note")).as("e la nota del tracker").isEqualTo("pesante");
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
