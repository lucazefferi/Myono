package app.myono.service;

import static app.myono.service.CatalogLinks.NO_CATALOG;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import app.myono.model.CatalogLinkedBy;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanExercise;
import app.myono.model.WorkoutExerciseLog;
import app.myono.model.WorkoutSession;
import app.myono.repository.TrainingPlanRepository;
import app.myono.repository.WorkoutSessionRepository;
import app.myono.util.IdGenerator;

/**
 * <b>Il consiglio di salire impara solo dalle sedute dello stesso esercizio</b> (Luca, 05/10).
 *
 * <p>«Sostituisci» cambia l'esercizio di una riga della scheda e lascia la riga: la panca inclinata prende il posto della
 * piana. Il consiglio di salire leggeva le ultime sedute della scheda per riga, e la storia della riga dell'inclinata
 * erano i salti della piana: tre sedute salite di cinque chili alla volta, e alla prima inclinata chiusa bene il
 * consiglio era +5, imparato da un altro esercizio. Adesso conta l'esercizio ({@code ExerciseKey}): l'inclinata non ha
 * salti alle spalle, e il passo è quello di partenza, due e mezzo.
 */
class TheRaiseLearnsOnlyFromTheSameExerciseTest {

    private static final String FLAT = "Barbell_Bench_Press_-_Medium_Grip";
    private static final String INCLINE = "Barbell_Incline_Bench_Press_-_Medium_Grip";

    private final UUID athlete = UUID.randomUUID();

    @Test
    @DisplayName("dopo «Sostituisci» il passo dell'inclinata non viene dai salti della piana")
    void theStepIsNotLearntFromTheExerciseBefore() {
        WorkoutSessionRepository sessions = mock(WorkoutSessionRepository.class);
        TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(call -> UUID.randomUUID());
        TransactionTemplate transactions = mock(TransactionTemplate.class);
        when(transactions.execute(any())).thenAnswer(call ->
                ((TransactionCallback<?>) call.getArgument(0)).doInTransaction(null));
        GymCoachService coach = mock(GymCoachService.class);
        when(coach.sessionContext(any(WorkoutSession.class))).thenReturn("context");
        when(coach.sessionSummary(any(UUID.class), any(String.class)))
                .thenReturn(app.myono.dto.GymCoachReply.unavailable("gym.coach.unavailable"));
        DailyCheckInService checkIns = mock(DailyCheckInService.class);
        when(checkIns.recent(any())).thenReturn(Optional.empty());
        WorkoutSessionService service = new WorkoutSessionService(sessions, plans, ids, coach,
                mock(InAppWorkoutHistory.class), TestClocks.utc(), transactions, new LoadProgression(),
                mock(SelfReportNotes.class), checkIns, mock(HeavyLegs.class),
                mock(org.springframework.context.ApplicationEventPublisher.class), NO_CATALOG, org.mockito.Mockito.mock(GymPain.class), mock(app.myono.service.GymCandidates.class));

        // La scheda adesso: la riga e' quella di sempre, l'esercizio e' l'inclinata.
        TrainingPlan plan = new TrainingPlan(UUID.randomUUID(), athlete, "Spinta");
        TrainingPlanExercise line = plan.addExercise(UUID.randomUUID(), "Panca inclinata con bilanciere", null);
        line.linkToCatalog(INCLINE, CatalogLinkedBy.CHOICE);
        when(plans.findByIdAndUserId(plan.getId(), athlete)).thenReturn(Optional.of(plan));

        // Due sedute d'inclinata chiuse a 60 (dal 02/11 la prima volta che un esercizio sale ne servono due di fila), e
        // prima sei di piana sulla stessa riga, salite di cinque ogni due.
        List<WorkoutSession> newestFirst = new ArrayList<>();
        WorkoutSession today = run(plan, line, "Panca inclinata con bilanciere", INCLINE, "60");
        newestFirst.add(today);
        newestFirst.add(run(plan, line, "Panca inclinata con bilanciere", INCLINE, "60"));
        for (String kg : List.of("90", "90", "85", "85", "80", "80")) {
            newestFirst.add(run(plan, line, "Panca piana con bilanciere", FLAT, kg));
        }
        when(sessions.findByIdAndUserId(today.getId(), athlete)).thenReturn(Optional.of(today));
        when(sessions.finishedWithExercises(eq(athlete), any(), any(), any())).thenReturn(newestFirst);

        service.finish(athlete, today.getId());

        assertThat(line.getCoachRaiseStepKg())
                .as("le ripetizioni dell'inclinata chiuse: si sale, ma del passo di partenza, non dei 5 della piana")
                .isEqualByComparingTo("2.5");
    }

    /** Una seduta della scheda con quell'esercizio sulla riga, quattro serie da 8 tutte spuntate. */
    private WorkoutSession run(TrainingPlan plan, TrainingPlanExercise line, String name, String catalogId,
            String kg) {
        WorkoutSession session = new WorkoutSession(UUID.randomUUID(), athlete, plan.getId(), plan.getName());
        WorkoutExerciseLog exercise = session.addExercise(UUID.randomUUID(), line.getId(), name);
        exercise.linkToCatalog(catalogId);
        for (int i = 0; i < 4; i++) {
            exercise.addSet(UUID.randomUUID(), "8", new BigDecimal(kg), (short) 90).toggle();
        }
        return session;
    }
}
