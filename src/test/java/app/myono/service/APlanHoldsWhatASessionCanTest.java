package app.myono.service;

import static app.myono.service.CatalogLinks.NO_CATALOG;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import app.myono.dto.PlanSaveForm;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanExercise;
import app.myono.repository.TrainingPlanRepository;
import app.myono.util.IdGenerator;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * Una scheda non tiene più di quanto una seduta sappia aprire.
 *
 * <p><b>Scan S-109.</b> I due «+» del costruttore aggiungevano un esercizio o una serie senza nessun
 * tetto: i tetti della classe valevano per le strade del modello e delle foto, non per il bottone, e
 * un bottone è una cosa che un ritentativo bloccato preme in un ciclo. Duecento pressioni erano
 * duecento esercizi, e una scheda così diventa una seduta che non si apre. Il numero è quello della
 * seduta ({@link WorkoutSessionService#MAX_EXERCISES_PER_SESSION} e
 * {@link WorkoutSessionService#MAX_SETS_PER_EXERCISE}), perché la seduta nasce copiando la scheda:
 * un numero solo per la stessa cosa.
 */
class APlanHoldsWhatASessionCanTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID PLAN = UUID.randomUUID();

    private TrainingPlanService service;
    private TrainingPlan plan;

    @BeforeEach
    void setUp() {
        TrainingPlanRepository plans = Mockito.mock(TrainingPlanRepository.class);
        service = new TrainingPlanService(plans, new IdGenerator(), new RestPeriod(),
                Mockito.mock(org.springframework.context.ApplicationEventPublisher.class), NO_CATALOG, CatalogLinks.NO_SWAPS, CatalogLinks.NO_HISTORY,
                org.mockito.Mockito.mock(app.myono.repository.MacroCycleDayRepository.class));
        plan = new TrainingPlan(PLAN, ATHLETE, "Push Day");
        when(plans.findByIdAndUserId(PLAN, ATHLETE)).thenReturn(Optional.of(plan));
    }

    @Test
    @DisplayName("il «+» degli esercizi si ferma dove si ferma la seduta")
    void theExercisesStopAtASessionsWorth() {
        for (int i = 0; i < 200; i++) {
            service.addExercise(ATHLETE, PLAN);
        }

        assertThat(plan.getExercises()).hasSize(WorkoutSessionService.MAX_EXERCISES_PER_SESSION);
        assertThat(service.addExercise(ATHLETE, PLAN)).as("oltre il tetto non nasce niente").isEmpty();
    }

    @Test
    @DisplayName("il «+» delle serie si ferma dove si ferma la seduta")
    void theSetsStopAtASessionsWorth() {
        service.addExercise(ATHLETE, PLAN);
        TrainingPlanExercise exercise = plan.getExercises().get(0);

        for (int i = 0; i < 500; i++) {
            service.addSet(ATHLETE, PLAN, exercise.getId());
        }

        assertThat(exercise.getSets()).hasSize(WorkoutSessionService.MAX_SETS_PER_EXERCISE);
    }

    /**
     * E il salvataggio completo tiene quello che il «+» ha fatto nascere.
     *
     * <p>Giro 3: il «+» arrivava a trenta e venti, ma il salvataggio completo - che parte con
     * «Aggiorna la scheda» e anche a ogni «+» - teneva le prime dodici righe e cancellava le altre in
     * silenzio. Il tredicesimo esercizio, appena nominato, spariva sotto un «salvato».
     */
    @Test
    @DisplayName("il salvataggio tiene ogni riga che il «+» può far nascere")
    void theFullSaveKeepsWhatThePlusMade() {
        for (int i = 0; i < 20; i++) {
            service.addExercise(ATHLETE, PLAN);
        }
        TrainingPlanExercise first = plan.getExercises().get(0);
        for (int i = 0; i < 15; i++) {
            service.addSet(ATHLETE, PLAN, first.getId());
        }

        PlanSaveForm form = new PlanSaveForm();
        form.setName("Push Day");
        List<PlanSaveForm.ExerciseRow> rows = new ArrayList<>();
        for (TrainingPlanExercise exercise : plan.getExercises()) {
            PlanSaveForm.ExerciseRow row = new PlanSaveForm.ExerciseRow();
            row.setId(exercise.getId());
            row.setName(rows.size() == 12 ? "Farmer walk" : "Esercizio " + rows.size());
            List<PlanSaveForm.SetRow> sets = new ArrayList<>();
            exercise.getSets().forEach(set -> {
                PlanSaveForm.SetRow one = new PlanSaveForm.SetRow();
                one.setId(set.getId());
                one.setReps("8");
                sets.add(one);
            });
            row.setSets(sets);
            rows.add(row);
        }
        form.setExercises(rows);

        service.saveAll(ATHLETE, PLAN, form);

        assertThat(plan.getExercises()).as("gli esercizi dopo il salva").hasSize(20);
        assertThat(plan.getExercises().get(12).getName()).isEqualTo("Farmer walk");
        assertThat(plan.getExercises().get(0).getSets()).as("le serie del primo").hasSize(16);
    }
}
