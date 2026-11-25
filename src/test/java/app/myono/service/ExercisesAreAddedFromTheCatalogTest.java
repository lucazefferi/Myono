package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.CatalogExercise;
import app.myono.model.CatalogLinkedBy;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanExercise;
import app.myono.repository.TrainingPlanRepository;
import app.myono.util.IdGenerator;

/**
 * <b>Il «+» della scheda aggiunge gli esercizi scelti nel catalogo con i filtri</b> (25/11, Luca: «5 ok»): col nome nella
 * lingua dell'atleta, collegati per scelta, con come si esegue e una serie; il nome scritto nella ricerca resta un
 * esercizio a sé; gli id che il catalogo non offre si saltano, e al tetto della scheda non entra niente.
 */
class ExercisesAreAddedFromTheCatalogTest {

    private static final ExerciseCatalog CATALOG = new ExerciseCatalog(app.myono.TestJson.mapper());
    private static final UUID ATHLETE = UUID.randomUUID();
    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";

    @Test
    @DisplayName("gli esercizi scelti arrivano nella scheda col nome, collegati, con una serie; gli id che non vanno si saltano")
    void theChosenAreAdded() {
        UUID planId = UUID.randomUUID();
        TrainingPlan plan = new TrainingPlan(planId, ATHLETE, "Spinta");
        TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
        when(plans.findByIdAndUserId(planId, ATHLETE)).thenReturn(Optional.of(plan));
        TrainingPlanService service = new TrainingPlanService(plans, new IdGenerator(), new RestPeriod(),
                mock(org.springframework.context.ApplicationEventPublisher.class), CatalogLinks.on(CATALOG),
                CatalogLinks.NO_SWAPS, CatalogLinks.NO_HISTORY, mock(app.myono.repository.MacroCycleDayRepository.class));

        Optional<UUID> first = service.addFromCatalog(ATHLETE, planId,
                List.of("Dumbbell_Flyes", "non-c-e", BENCH, "Dumbbell_Flyes"), "Pippo bulgaro", "it");

        assertThat(plan.getExercises()).extracting(TrainingPlanExercise::getName)
                .containsExactly("Croci con manubri", "Panca piana con bilanciere", "Pippo bulgaro");
        TrainingPlanExercise flyes = plan.getExercises().get(0);
        assertThat(first).contains(flyes.getId());
        assertThat(flyes.getCatalogId()).isEqualTo("Dumbbell_Flyes");
        assertThat(flyes.getCatalogLinkedBy()).isEqualTo(CatalogLinkedBy.CHOICE);
        assertThat(flyes.getNotes()).isEqualTo(CATALOG.find("Dumbbell_Flyes").map(CatalogExercise::cueIt).orElseThrow());
        assertThat(plan.getExercises()).allSatisfy(exercise -> assertThat(exercise.getSets()).hasSize(1));
        assertThat(plan.getExercises().get(2).getCatalogId()).as("il nome scritto resta un esercizio a sé").isNull();

        assertThat(service.addFromCatalog(ATHLETE, planId, List.of("non-c-e"), " ", "it")).isEmpty();
        for (int i = plan.getExercises().size(); i < WorkoutSessionService.MAX_EXERCISES_PER_SESSION; i++) {
            plan.addExercise(UUID.randomUUID(), "Riempi " + i, null).addSet(UUID.randomUUID(), "8", BigDecimal.TEN, null);
        }
        assertThat(service.addFromCatalog(ATHLETE, planId, List.of(BENCH), null, "it")).as("al tetto non entra niente")
                .isEmpty();
        assertThat(plan.getExercises()).hasSize(WorkoutSessionService.MAX_EXERCISES_PER_SESSION);
    }

    @Test
    @DisplayName("la seduta: gli scelti e il nome scritto diventano esercizi aggiunti, collegati, con una serie vuota")
    void theSessionGetsThemToo() {
        UUID sessionId = UUID.randomUUID();
        app.myono.repository.WorkoutSessionRepository sessions = mock(app.myono.repository.WorkoutSessionRepository.class);
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(call -> UUID.randomUUID());
        WorkoutSessionService service = new WorkoutSessionService(sessions, mock(TrainingPlanRepository.class), ids,
                mock(GymCoachService.class), mock(InAppWorkoutHistory.class), mock(AthleteClock.class),
                mock(org.springframework.transaction.support.TransactionTemplate.class), new LoadProgression(),
                mock(SelfReportNotes.class), mock(DailyCheckInService.class), mock(HeavyLegs.class),
                mock(org.springframework.context.ApplicationEventPublisher.class), CatalogLinks.on(CATALOG),
                mock(GymPain.class), mock(GymCandidates.class));
        app.myono.model.WorkoutSession session = new app.myono.model.WorkoutSession(sessionId, ATHLETE, null,
                "Palestra libera");
        when(sessions.findByIdAndUserId(sessionId, ATHLETE)).thenReturn(Optional.of(session));

        Optional<UUID> first = service.addFromCatalog(ATHLETE, sessionId, List.of("ring-row", "nope", "ring-row"),
                "Pippo bulgaro", "it");

        assertThat(session.getExercises()).extracting(app.myono.model.WorkoutExerciseLog::getExerciseName)
                .containsExactly("Rematore agli anelli", "Pippo bulgaro");
        app.myono.model.WorkoutExerciseLog rings = session.getExercises().get(0);
        assertThat(first).contains(rings.getId());
        assertThat(rings.getCatalogId()).isEqualTo("ring-row");
        assertThat(rings.isAddedDuringSession()).isTrue();
        assertThat(session.getExercises()).allSatisfy(exercise -> {
            assertThat(exercise.getSets()).hasSize(1);
            assertThat(exercise.getSets().get(0).isCompleted()).isFalse();
        });
        assertThat(session.getExercises().get(1).getCatalogId()).isNull();
        assertThat(service.addFromCatalog(ATHLETE, sessionId, List.of("nope"), null, "it")).isEmpty();
    }
}
