package app.hybrx.service;

import static app.hybrx.service.CatalogLinks.NO_CATALOG;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.hybrx.model.TrainingPlan;
import app.hybrx.model.WorkoutSession;
import app.hybrx.repository.TrainingPlanRepository;
import app.hybrx.repository.WorkoutSessionRepository;
import app.hybrx.util.IdGenerator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The load progression reads a bounded window of history, not all of it.
 *
 * <p>Written after a performance audit of my own code. Finishing a workout triggers the progression
 * analysis, and that read asked for <em>every</em> finished run of the schedule — with each session's
 * exercises and sets eagerly attached. On the synchronous path of pressing "Termina", for an athlete
 * two years into a weekly routine, that is a hundred sessions loaded to decide whether to add 2.5 kg,
 * and it grew for as long as they kept training.
 *
 * <p>So the property worth pinning is not what the analysis concludes — {@link LoadProgressionTest}
 * covers that — but that the query it feeds on can never grow without bound.
 *
 * <p>Dal 02/11 la storia è dell'esercizio, da ogni scheda ({@code finishedWithExercises}), e non più delle sole sedute di
 * questa scheda: il tetto è lo stesso.
 */
class ProgressionWindowTest {

    private WorkoutSessionRepository sessions;
    private TrainingPlanRepository plans;
    private WorkoutSessionService service;

    private final UUID athlete = UUID.randomUUID();
    private final UUID planId = UUID.randomUUID();
    private final UUID sessionId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        sessions = mock(WorkoutSessionRepository.class);
        plans = mock(TrainingPlanRepository.class);
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(call -> UUID.randomUUID());

        // A template that actually runs its callback, so finishing reaches the progression read.
        TransactionTemplate transactions = mock(TransactionTemplate.class);
        when(transactions.execute(any())).thenAnswer(call ->
                ((TransactionCallback<?>) call.getArgument(0)).doInTransaction(null));

        // The coach is not what this test is about: answer "unavailable", which is the shape
        // finishing takes when no provider is configured.
        GymCoachService coach = mock(GymCoachService.class);
        when(coach.sessionContext(any(WorkoutSession.class))).thenReturn("context");
        when(coach.sessionSummary(any(UUID.class), any(String.class)))
                .thenReturn(app.hybrx.dto.GymCoachReply.unavailable("gym.coach.unavailable"));

        service = new WorkoutSessionService(sessions, plans, ids, coach,
                mock(InAppWorkoutHistory.class), TestClocks.utc(), transactions,
                new LoadProgression(), mock(SelfReportNotes.class),
                mock(DailyCheckInService.class),
                mock(HeavyLegs.class),
                mock(org.springframework.context.ApplicationEventPublisher.class), NO_CATALOG, org.mockito.Mockito.mock(GymPain.class), mock(app.hybrx.service.GymCandidates.class));

        TrainingPlan plan = new TrainingPlan(planId, athlete, "Push Day");
        app.hybrx.model.TrainingPlanExercise bench = plan.addExercise(UUID.randomUUID(), "Panca piana", null);
        WorkoutSession session = new WorkoutSession(sessionId, athlete, planId, "Push Day");
        session.addExercise(UUID.randomUUID(), bench.getId(), "Panca piana")
                .addSet(UUID.randomUUID(), "8", new java.math.BigDecimal("50"), (short) 90);
        when(sessions.findByIdAndUserId(sessionId, athlete)).thenReturn(Optional.of(session));
        when(plans.findByIdAndUserId(planId, athlete)).thenReturn(Optional.of(plan));
        when(sessions.finishedWithExercises(any(), any(), any(), any())).thenReturn(List.of());
    }

    @Test
    @DisplayName("finishing a workout reads a bounded page of past runs, never the whole history")
    void theHistoryReadIsPaged() {
        service.finish(athlete, sessionId);

        ArgumentCaptor<Pageable> page = ArgumentCaptor.forClass(Pageable.class);
        verify(sessions).finishedWithExercises(eq(athlete), any(), any(), page.capture());

        assertThat(page.getValue().isPaged())
                .as("an unpaged read grows with the athlete's history for ever")
                .isTrue();
        assertThat(page.getValue().getPageSize())
                .as("and the window stays small enough to be free on the finish path")
                .isPositive()
                .isLessThanOrEqualTo(50);
    }
}
