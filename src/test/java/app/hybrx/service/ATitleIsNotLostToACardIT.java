package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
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

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.RequiresDocker;
import app.hybrx.dto.PlanSaveForm;
import app.hybrx.dto.ScannedSchedule.ScannedExercise;
import app.hybrx.dto.ScannedSchedule.ScannedSet;
import app.hybrx.repository.TrainingPlanRepository;

/**
 * <b>Il titolo cambiato non lo rimette com'era una carta che si salva insieme</b> (05/10, la scheda modificabile sul
 * posto). Il titolo e ogni carta sono moduli che si salvano da soli, con richieste loro, e una carta scritta tocca la
 * riga della scheda ({@code updated_at}). Senza {@code @DynamicUpdate} su {@code TrainingPlan} la carta riscriveva la
 * riga intera, con il nome che aveva letto: un salvataggio della carta cominciato prima del titolo e finito dopo lo
 * rimetteva com'era. Nella pagina le richieste sono in fila, ma due schede aperte - il telefono e il computer - non lo
 * sono. Le due transazioni intrecciate davvero, su PostgreSQL: la carta legge, il titolo si salva tutto, poi la carta
 * chiude.
 */
@SpringBootTest
@RequiresDocker
class ATitleIsNotLostToACardIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TrainingPlanService plans;
    @Autowired private TrainingPlanRepository repository;
    @Autowired private TransactionTemplate transactions;

    @Test
    @DisplayName("una carta salvata a cavallo del titolo non rimette il nome di prima")
    void theCardDoesNotUndoTheTitle() throws Exception {
        UUID athlete = app.hybrx.ItUsers.insert(jdbc, "title-and-card");
        UUID card = plans.createBuilderPlans(athlete, List.of(new TrainingPlanService.CoachPlanDraft("Spinta", null,
                List.of(new ScannedExercise("Panca piana", List.of(new ScannedSet("8", null, null)), null)))))
                .orElseThrow().ids().get(0);
        Map<String, Object> line = jdbc.queryForMap("""
                SELECT e.id AS exercise, e.name, s.id AS set FROM training_plan_exercises e
                  JOIN training_plan_sets s ON s.exercise_id = e.id WHERE e.plan_id = ?
                """, card);

        CountDownLatch cardRead = new CountDownLatch(1);
        CountDownLatch titleSaved = new CountDownLatch(1);
        ExecutorService other = Executors.newSingleThreadExecutor();
        try {
            Future<?> saving = other.submit(() -> transactions.executeWithoutResult(status -> {
                // La carta legge la scheda, con il nome di adesso; poi aspetta che il titolo si salvi.
                repository.findByIdAndUserId(card, athlete).orElseThrow();
                cardRead.countDown();
                await(titleSaved);
                assertThat(plans.saveAll(athlete, card, cardForm((UUID) line.get("exercise"), (String) line.get("name"),
                        (UUID) line.get("set"))))
                        .isEmpty();
            }));
            await(cardRead);
            PlanSaveForm title = new PlanSaveForm();
            title.setName("Spinta pesante");
            assertThat(plans.saveAll(athlete, card, title)).isEmpty();
            titleSaved.countDown();
            saving.get(10, TimeUnit.SECONDS);
        } finally {
            other.shutdownNow();
        }

        assertThat(jdbc.queryForObject("SELECT name FROM training_plans WHERE id = ?", String.class, card))
                .as("il titolo").isEqualTo("Spinta pesante");
        assertThat(jdbc.queryForObject("SELECT reps FROM training_plan_sets WHERE id = ?", String.class,
                line.get("set"))).as("e la carta").isEqualTo("10");
    }

    /** La carta com'è nella pagina: il suo esercizio, la serie con 10 ripetizioni, e nessun nome della scheda. */
    private static PlanSaveForm cardForm(UUID exercise, String name, UUID set) {
        PlanSaveForm.SetRow row = new PlanSaveForm.SetRow();
        row.setId(set);
        row.setReps("10");
        PlanSaveForm.ExerciseRow written = new PlanSaveForm.ExerciseRow();
        written.setId(exercise);
        written.setName(name);
        written.setSets(new ArrayList<>(List.of(row)));
        PlanSaveForm form = new PlanSaveForm();
        form.setExercises(new ArrayList<>(List.of(written)));
        return form;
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
