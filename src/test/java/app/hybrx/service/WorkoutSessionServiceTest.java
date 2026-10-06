package app.hybrx.service;

import static app.hybrx.service.CatalogLinks.NO_CATALOG;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;

import app.hybrx.model.TrainingPlan;
import app.hybrx.model.WorkoutSession;
import app.hybrx.repository.TrainingPlanRepository;
import app.hybrx.repository.WorkoutSessionRepository;
import app.hybrx.util.IdGenerator;

/**
 * Starting, keeping and removing workouts.
 *
 * <p>There used to be a ceiling of five hundred stored workouts, the oldest deleted to make room,
 * against a loop pressing "Esegui". The rule of one open workout at a time already stops that loop,
 * and past two years of training the ceiling deleted real history and the gym records computed from
 * it (scan S-039). It is gone: a workout stays as long as the account does.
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
                mock(org.springframework.context.ApplicationEventPublisher.class), NO_CATALOG, org.mockito.Mockito.mock(GymPain.class));

        TrainingPlan plan = new TrainingPlan(planId, athlete, "Push Day");
        plan.addExercise(UUID.randomUUID(), "Panca piana", null)
                .addSet(UUID.randomUUID(), "8", null, (short) 90);
        when(plans.findByIdAndUserId(planId, athlete)).thenReturn(Optional.of(plan));
    }

    /** Scan S-039: two years and more of training is history, not something to make room from. */
    @Test
    @DisplayName("a thousand stored workouts: the new one starts, and nothing is deleted")
    void nothingIsDeletedToMakeRoom() {
        when(sessions.countByUserId(athlete)).thenReturn(1_000L);

        assertThat(service.start(athlete, planId).started()).isTrue();

        verify(sessions, never()).deleteAll(any());
        verify(history, never()).forget(any(), any());
        verify(sessions).save(any(WorkoutSession.class));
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

    /**
     * Una scheda senza esercizi non si esegue, e non lo decide solo il bottone spento.
     *
     * <p>Verifiche del taglio 4a (26/09, server D2 e browser D3): «Esegui» è spento sulla riga di una
     * scheda vuota, ma il server la avviava lo stesso - da una pagina aperta prima di svuotarla, o con
     * una richiesta a mano. Nasceva una seduta senza esercizi che diventava l'allenamento aperto, e
     * ogni altro «Esegui» veniva rifiutato con «hai già un allenamento in corso»; chi premeva
     * «Termina» registrava un allenamento vuoto e spendeva una chiamata al modello.
     */
    @Test
    @DisplayName("una scheda vuota non avvia niente, e lo dice")
    void anEmptyScheduleStartsNothing() {
        UUID empty = UUID.randomUUID();
        when(plans.findByIdAndUserId(empty, athlete))
                .thenReturn(Optional.of(new TrainingPlan(empty, athlete, "Vuota")));

        app.hybrx.dto.WorkoutStart start = service.start(athlete, empty);

        assertThat(start.started()).isFalse();
        assertThat(start.planWasEmpty()).as("il perché, da dire").isTrue();
        verify(sessions, never()).save(any());
    }
}
