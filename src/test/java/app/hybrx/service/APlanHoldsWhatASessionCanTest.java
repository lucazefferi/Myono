package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import app.hybrx.model.TrainingPlan;
import app.hybrx.model.TrainingPlanExercise;
import app.hybrx.repository.TrainingPlanRepository;
import app.hybrx.util.IdGenerator;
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
                Mockito.mock(org.springframework.context.ApplicationEventPublisher.class));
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
}
