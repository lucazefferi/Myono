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
import app.myono.model.ExerciseLoad;

/**
 * <b>Un collegamento fatto mentre la lettura del carico è a metà resta</b> (05/10, lotto 5 del catalogo). La lettura
 * del carico ({@code ExerciseReader}) corre in sottofondo dopo ogni salvataggio, legge la riga dell'esercizio e la
 * scrive un attimo dopo; se nel frattempo l'atleta ha riscritto il nome con uno del catalogo, una riga riscritta intera
 * rimetteva il collegamento com'era quando la lettura l'aveva letta: niente. Con {@code @DynamicUpdate} ognuno scrive
 * le colonne che cambia. Qui le due transazioni intrecciate davvero, su PostgreSQL: la lettura legge e scrive, la carta
 * si salva tutta, poi la lettura chiude. (Era «Collega al catalogo», tolto il 05/10: il gesto che collega adesso è il
 * nome.)
 */
@SpringBootTest
@RequiresDocker
class ALinkIsNotLostToTheLoadReadingIT extends DatabaseIntegrationTestBase {

    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate transactions;
    @Autowired private TrainingPlanService plans;
    @Autowired private ExerciseReadingStore store;

    @Test
    @DisplayName("il collegamento scritto durante la lettura del carico resta, e la lettura anche")
    void theLinkSurvivesTheReading() throws Exception {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "link-race");
        UUID card = plans.createBuilderPlans(athlete, List.of(new TrainingPlanService.CoachPlanDraft("Spinta", null,
                List.of(new ScannedExercise("Panca personal", List.of(new ScannedSet("8", null, null)), null)))))
                .orElseThrow().ids().get(0);
        UUID exercise = jdbc.queryForObject("SELECT id FROM training_plan_exercises WHERE plan_id = ?", UUID.class,
                card);

        CountDownLatch readingRead = new CountDownLatch(1);
        CountDownLatch linkSaved = new CountDownLatch(1);
        ExecutorService reader = Executors.newSingleThreadExecutor();
        try {
            Future<Integer> reading = reader.submit(() -> transactions.execute(status -> {
                int written = store.write(athlete, List.of(new ExerciseReadingStore.Written(exercise, "Panca personal",
                        new ExerciseTable.Reading(ExerciseLoad.UPPER, null))));
                readingRead.countDown();
                await(linkSaved);
                return written;
            }));
            await(readingRead);
            app.myono.dto.PlanSaveForm.ExerciseRow row = new app.myono.dto.PlanSaveForm.ExerciseRow();
            row.setId(exercise);
            row.setName("bench press");
            app.myono.dto.PlanSaveForm form = new app.myono.dto.PlanSaveForm();
            form.setExercises(new java.util.ArrayList<>(List.of(row)));
            assertThat(plans.saveAll(athlete, card, form)).isEmpty();
            linkSaved.countDown();
            assertThat(reading.get(10, TimeUnit.SECONDS)).isEqualTo(1);
        } finally {
            reader.shutdownNow();
        }

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT name, catalog_id, catalog_linked_by, muscle_load FROM training_plan_exercises WHERE id = ?",
                exercise);
        assertThat(row.get("catalog_id")).as("il collegamento").isEqualTo(BENCH);
        assertThat(row.get("catalog_linked_by")).isEqualTo("ALIAS");
        assertThat(row.get("name")).as("e il nome standard").isEqualTo("Panca piana con bilanciere");
        assertThat(row.get("muscle_load")).as("e la lettura").isEqualTo("UPPER");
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
