package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.support.TransactionTemplate;

import app.hybrx.model.TrainingPlan;
import app.hybrx.model.WorkoutSession;
import app.hybrx.repository.TrainingPlanRepository;
import app.hybrx.repository.WorkoutSessionRepository;
import app.hybrx.util.IdGenerator;

/**
 * The ceiling on stored workouts, and the rolling register that keeps it.
 *
 * <p>The limit is not there to ration anything — five hundred is about two years of training four
 * times a week. It is there because a stuck form-resubmit, or a script pressing "Esegui" in a loop,
 * otherwise writes rows until somebody notices the bill. What matters in these tests is therefore
 * the abuse case, not the ordinary one: that the athlete is never blocked, and that the pruning
 * still frees space when every session is unfinished, which is exactly what a loop produces.
 */
class WorkoutSessionServiceTest {

    private WorkoutSessionRepository sessions;
    private TrainingPlanRepository plans;
    private WorkoutSessionService service;
    private InAppWorkoutHistory history;

    private final UUID athlete = UUID.randomUUID();
    private final UUID planId = UUID.randomUUID();
    private AthleteClock clock;

    @BeforeEach
    void setUp() {
        sessions = mock(WorkoutSessionRepository.class);
        plans = mock(TrainingPlanRepository.class);
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(call -> UUID.randomUUID());

        history = mock(InAppWorkoutHistory.class);
        // A session can now be moved to when it really happened, and "when" is a wall clock in the
        // athlete's zone. Pinned here so these tests do not start depending on where they run.
        clock = mock(AthleteClock.class);
        when(clock.zoneOf(org.mockito.ArgumentMatchers.any(UUID.class)))
                .thenReturn(java.time.ZoneId.of("Europe/Rome"));
        service = new WorkoutSessionService(
                sessions, plans, ids, mock(GymCoachService.class), history, clock,
                mock(TransactionTemplate.class), new LoadProgression(),
                mock(SelfReportNotes.class), mock(DailyCheckInService.class),
                mock(HeavyLegs.class),
                mock(org.springframework.context.ApplicationEventPublisher.class));

        TrainingPlan plan = new TrainingPlan(planId, athlete, "Push Day");
        plan.addExercise(UUID.randomUUID(), "Panca piana", null)
                .addSet(UUID.randomUUID(), "8", null, (short) 90);
        when(plans.findByIdAndUserId(planId, athlete)).thenReturn(Optional.of(plan));
    }

    private List<WorkoutSession> oldWorkouts(int count) {
        return java.util.stream.IntStream.range(0, count)
                .mapToObj(i -> new WorkoutSession(UUID.randomUUID(), athlete, planId, "Old"))
                .toList();
    }

    @Test
    @DisplayName("under the ceiling, nothing is deleted")
    void keepsEverythingUnderTheCeiling() {
        when(sessions.countByUserId(athlete)).thenReturn(12L);

        assertThat(service.start(athlete, planId).started()).isTrue();

        verify(sessions, never()).deleteAll(any());
    }

    /**
     * The rolling register. Starting the 501st retires the first — the athlete trains, and the
     * table stops growing.
     */
    @Test
    @DisplayName("at the ceiling, the oldest workout is retired and the new one still starts")
    void retiresTheOldestAtTheCeiling() {
        when(sessions.countByUserId(athlete))
                .thenReturn((long) WorkoutSessionService.MAX_SESSIONS_PER_USER);
        List<WorkoutSession> oldest = oldWorkouts(1);
        when(sessions.findByUserIdOrderByStartedAtAsc(eq(athlete), any(Pageable.class)))
                .thenReturn(oldest);

        assertThat(service.start(athlete, planId).started()).isTrue();

        verify(sessions).deleteAll(oldest);
        verify(sessions).save(any(WorkoutSession.class));
    }

    /**
     * The case the cap exists for. A loop pressing "Esegui" leaves hundreds of *unfinished*
     * sessions, so a prune that only retired finished ones would find nothing eligible and the
     * table would grow regardless. Age decides, not state.
     */
    @Test
    @DisplayName("past the ceiling, it frees as much room as it needs in one go")
    void freesTheWholeExcessAtOnce() {
        when(sessions.countByUserId(athlete))
                .thenReturn(WorkoutSessionService.MAX_SESSIONS_PER_USER + 9L);
        when(sessions.findByUserIdOrderByStartedAtAsc(eq(athlete), any(Pageable.class)))
                .thenReturn(oldWorkouts(10));

        service.start(athlete, planId);

        // Ten over, so ten retired: the nine excess plus room for the one being started.
        ArgumentCaptor<Pageable> asked = ArgumentCaptor.forClass(Pageable.class);
        verify(sessions).findByUserIdOrderByStartedAtAsc(eq(athlete), asked.capture());
        assertThat(asked.getValue().getPageSize()).isEqualTo(10);
    }

    // ---------- removing a workout ----------

    /**
     * The cascade is the entity's, not this method's: {@code WorkoutSession} owns its exercises with
     * {@code cascade = ALL, orphanRemoval = true}, each exercise owns its sets the same way, and
     * both foreign keys are {@code ON DELETE CASCADE}. So the test that matters is that the root is
     * handed to {@code delete} — a hand-written cascade here would be a third place to keep in step.
     */
    @Test
    @DisplayName("deleting a workout hands the whole session to the repository, children included")
    void deletesTheWholeSession() {
        UUID sessionId = UUID.randomUUID();
        WorkoutSession session = new WorkoutSession(sessionId, athlete, planId, "Push Day");
        session.addExercise(UUID.randomUUID(), UUID.randomUUID(), "Panca piana")
                .addSet(UUID.randomUUID(), "8", null, (short) 90);
        when(sessions.findByIdAndUserId(sessionId, athlete)).thenReturn(Optional.of(session));

        assertThat(service.delete(athlete, sessionId)).isTrue();

        verify(sessions).delete(session);
    }

    /** Somebody else's id is simply not found, which is the whole tenant check (spec §7.6). */
    @Test
    @DisplayName("a workout belonging to someone else is not deleted, and says nothing about it")
    void cannotDeleteSomebodyElsesWorkout() {
        UUID theirs = UUID.randomUUID();
        // No stubbing: findByIdAndUserId returns empty for this (id, userId) pair.

        assertThat(service.delete(athlete, theirs)).isFalse();

        verify(sessions, never()).delete(any(WorkoutSession.class));
    }

    /** A page left open whose Delete refers to a workout already gone must do nothing, not throw. */
    @Test
    @DisplayName("deleting a workout that is already gone is a no-op")
    void deletingTwiceIsHarmless() {
        UUID sessionId = UUID.randomUUID();

        assertThat(service.delete(athlete, sessionId)).isFalse();
    }

    @Test
    @DisplayName("a schedule that is not the athlete's starts nothing and deletes nothing")
    void refusesSomebodyElsesSchedule() {
        UUID stranger = UUID.randomUUID();

        assertThat(service.start(stranger, planId).started()).isFalse();

        verify(sessions, never()).save(any());
        verify(sessions, never()).deleteAll(any());
        // The ceiling is never even consulted: there is nothing to make room for.
        verify(sessions, never()).countByUserId(any());
    }
}
