package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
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
import app.hybrx.dto.ScannedSchedule.ScannedExercise;
import app.hybrx.dto.ScannedSchedule.ScannedSet;
import app.hybrx.model.WorkoutExerciseLog;
import app.hybrx.repository.WorkoutSessionRepository;

/**
 * <b>«Collega» e «Scollega» valgono anche per le sedute già fatte da quella voce</b> (05/10, scan del ramo del
 * catalogo). Senza, le sedute di prima restavano per nome e quelle nuove per esercizio, e nei record comparivano due
 * righe con lo stesso nome. Si spostano solo le sedute che erano quella voce così com'era: non una sostituita nel
 * tracker con un esercizio più leggero, non quelle di un esercizio che la voce era prima di un «Sostituisci», e non
 * quelle di un altro atleta. Su PostgreSQL: l'aggiornamento è SQL nativo, e un id vuoto si lega come null.
 */
@SpringBootTest
@RequiresDocker
class ALinkReachesTheSessionsOfItsLineIT extends DatabaseIntegrationTestBase {

    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";
    private static final String SQUAT = "Barbell_Squat";

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TrainingPlanService plans;
    @Autowired private TransactionTemplate transactions;
    @Autowired private WorkoutSessionRepository sessions;

    @Test
    @DisplayName("collegata, le sue sedute libere vanno con lei; scollegata, tornano libere; le altre restano")
    void theSessionsFollowTheLink() {
        UUID athlete = app.hybrx.ItUsers.insert(jdbc, "link-sessions");
        UUID other = app.hybrx.ItUsers.insert(jdbc, "link-sessions-other");
        UUID card = plans.createBuilderPlans(athlete, List.of(new TrainingPlanService.CoachPlanDraft("Spinta", null,
                List.of(new ScannedExercise("Panca personal", List.of(new ScannedSet("8", null, null)), null)))))
                .orElseThrow().ids().get(0);
        UUID line = jdbc.queryForObject("SELECT id FROM training_plan_exercises WHERE plan_id = ?", UUID.class, card);

        UUID before = note(athlete, card, line, null, null, "2026-09-01T17:00:00Z");
        UUID lighter = note(athlete, card, line, null, "Panca personal", "2026-09-03T17:00:00Z");
        UUID wasSquat = note(athlete, card, line, SQUAT, null, "2026-08-20T17:00:00Z");
        UUID theirs = note(other, null, line, null, null, "2026-09-02T17:00:00Z");

        assertThat(plans.linkTo(athlete, card, line, BENCH)).isTrue();
        assertThat(catalogOf(before)).isEqualTo(BENCH);
        assertThat(catalogOf(lighter)).as("sostituita nel tracker: non era la panca").isNull();
        assertThat(catalogOf(wasSquat)).as("era un altro esercizio, prima di un «Sostituisci»").isEqualTo(SQUAT);
        assertThat(catalogOf(theirs)).as("un altro atleta").isNull();

        assertThat(plans.unlink(athlete, card, line)).isTrue();
        assertThat(catalogOf(before)).isNull();
        assertThat(catalogOf(wasSquat)).isEqualTo(SQUAT);
    }

    /**
     * La riga di una seduta la scrivono due gesti: il tracker, che salva l'esercizio intero, e «Collega», che scrive il
     * solo {@code catalog_id}. Senza {@code @DynamicUpdate} su {@code WorkoutExerciseLog} un salvataggio del tracker
     * cominciato prima del collegamento e finito dopo rimetteva il collegamento com'era: niente. Le due transazioni
     * intrecciate davvero: il tracker legge, «Collega» si salva tutto, poi il tracker chiude.
     */
    @Test
    @DisplayName("un salvataggio del tracker a metà non cancella il collegamento appena scritto")
    void theTrackerDoesNotUndoTheLink() throws Exception {
        UUID athlete = app.hybrx.ItUsers.insert(jdbc, "link-tracker");
        UUID card = plans.createBuilderPlans(athlete, List.of(new TrainingPlanService.CoachPlanDraft("Spinta", null,
                List.of(new ScannedExercise("Panca personal", List.of(new ScannedSet("8", null, null)), null)))))
                .orElseThrow().ids().get(0);
        UUID line = jdbc.queryForObject("SELECT id FROM training_plan_exercises WHERE plan_id = ?", UUID.class, card);
        UUID note = note(athlete, card, line, null, null, "2026-09-01T17:00:00Z");
        UUID session = jdbc.queryForObject("SELECT session_id FROM workout_exercise_notes WHERE id = ?", UUID.class,
                note);

        CountDownLatch trackerRead = new CountDownLatch(1);
        CountDownLatch linkSaved = new CountDownLatch(1);
        ExecutorService tracker = Executors.newSingleThreadExecutor();
        try {
            Future<?> saving = tracker.submit(() -> transactions.executeWithoutResult(status -> {
                WorkoutExerciseLog exercise = sessions.findByIdAndUserId(session, athlete).orElseThrow()
                        .getExercises().get(0);
                exercise.updateNote("pesante");
                trackerRead.countDown();
                await(linkSaved);
            }));
            await(trackerRead);
            assertThat(plans.linkTo(athlete, card, line, BENCH)).isTrue();
            linkSaved.countDown();
            saving.get(10, TimeUnit.SECONDS);
        } finally {
            tracker.shutdownNow();
        }

        Map<String, Object> row = jdbc.queryForMap("SELECT catalog_id, note FROM workout_exercise_notes WHERE id = ?",
                note);
        assertThat(row.get("catalog_id")).as("il collegamento").isEqualTo(BENCH);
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

    private String catalogOf(UUID note) {
        return jdbc.queryForObject("SELECT catalog_id FROM workout_exercise_notes WHERE id = ?", String.class, note);
    }

    private UUID note(UUID athlete, UUID card, UUID line, String catalogId, String replacedFrom, String when) {
        UUID session = UUID.randomUUID();
        Instant started = Instant.parse(when);
        jdbc.update("""
                INSERT INTO workout_sessions (id, user_id, plan_id, plan_name, started_at, finished_at)
                VALUES (?, ?, ?, 'Spinta', ?, ?)
                """, session, athlete, card, Timestamp.from(started), Timestamp.from(started.plusSeconds(3600)));
        UUID note = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO workout_exercise_notes (id, session_id, position, exercise_name, plan_exercise_id,
                                                    catalog_id, replaced_from)
                VALUES (?, ?, 1, 'Panca personal', ?, ?, ?)
                """, note, session, line, catalogId, replacedFrom);
        return note;
    }
}
