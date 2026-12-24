package app.myono.service;

import static app.myono.service.CatalogLinks.NO_CATALOG;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import app.myono.dto.UsedVariant;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanExercise;
import app.myono.model.WorkoutExerciseLog;
import app.myono.model.WorkoutSession;
import app.myono.repository.TrainingPlanRepository;
import app.myono.repository.WorkoutSessionRepository;
import app.myono.util.IdGenerator;

/**
 * <b>«Imposta una variante»</b> (23/12, Luca: «voglio anche un opzione "aggiungi variante" per ogni esercizio», «La
 * variante è un testo libero scelto da utente»): the text goes on today's exercise and the schedule remembers it, like
 * «Braccio singolo»; the chips are the variants already used for that exercise, a few, without the one it has now.
 */
class AVariantIsRememberedByTheScheduleTest {

    private static final String PUSHDOWN = "Triceps_Pushdown";

    private final UUID athlete = UUID.randomUUID();
    private final UUID planId = UUID.randomUUID();
    private final UUID sessionId = UUID.randomUUID();

    private WorkoutSessionService service;
    private WorkoutSessionRepository sessions;
    private WorkoutSession session;
    private TrainingPlanExercise line;
    private WorkoutExerciseLog today;

    @BeforeEach
    void aPushdownDay() {
        sessions = mock(WorkoutSessionRepository.class);
        TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(call -> UUID.randomUUID());
        TransactionTemplate transactions = mock(TransactionTemplate.class);
        when(transactions.execute(any())).thenAnswer(call ->
                ((TransactionCallback<?>) call.getArgument(0)).doInTransaction(null));
        service = new WorkoutSessionService(sessions, plans, ids, mock(GymCoachService.class),
                mock(InAppWorkoutHistory.class), TestClocks.utc(), transactions,
                new LoadProgression(), mock(SelfReportNotes.class),
                mock(DailyCheckInService.class), mock(HeavyLegs.class),
                mock(org.springframework.context.ApplicationEventPublisher.class), NO_CATALOG, mock(GymPain.class),
                mock(GymCandidates.class));

        TrainingPlan plan = new TrainingPlan(planId, athlete, "Braccia");
        line = plan.addExercise(UUID.randomUUID(), "Push down al cavo", null);
        line.addSet(UUID.randomUUID(), "10", new BigDecimal("40"), (short) 60);

        session = new WorkoutSession(sessionId, athlete, planId, "Braccia");
        today = session.addExercise(UUID.randomUUID(), line.getId(), "Push down al cavo");
        today.addSet(UUID.randomUUID(), "10", new BigDecimal("40"), (short) 60);

        when(sessions.findByIdAndUserId(sessionId, athlete)).thenReturn(Optional.of(session));
        when(plans.findByIdAndUserId(planId, athlete)).thenReturn(Optional.of(plan));
    }

    @Test
    @DisplayName("la variante va sull'esercizio di oggi, pulita, e la scheda la ricorda; vuota la toglie da tutti e due")
    void theVariantGoesOnTodayAndOnTheSchedule() {
        service.variant(athlete, sessionId, today.getId(), "  braccio   singolo ");

        assertThat(today.getVariant()).isEqualTo("braccio singolo");
        assertThat(line.getVariant()).as("the next «Esegui» starts from it").isEqualTo("braccio singolo");

        service.variant(athlete, sessionId, today.getId(), " ");

        assertThat(today.getVariant()).isNull();
        assertThat(line.getVariant()).isNull();
    }

    @Test
    @DisplayName("un esercizio sostituito per oggi non è quello della scheda: la variante resta di oggi")
    void aSwapForTodayLeavesTheScheduleAlone() {
        today.replaceWith("Dip alle parallele");

        service.variant(athlete, sessionId, today.getId(), "con zavorra");

        assertThat(today.getVariant()).isEqualTo("con zavorra");
        assertThat(line.getVariant()).isNull();
    }

    @Test
    @DisplayName("non di un altro atleta, non a seduta chiusa")
    void onlyOnTheAthletesOpenWorkout() {
        service.variant(UUID.randomUUID(), sessionId, today.getId(), "braccio singolo");
        assertThat(today.getVariant()).as("another athlete does not find the workout").isNull();

        session.finish();
        service.variant(athlete, sessionId, today.getId(), "braccio singolo");
        assertThat(today.getVariant()).as("a finished workout is not rewritten").isNull();
    }

    @Test
    @DisplayName("le varianti già usate: di quell'esercizio, le più recenti prima, una per scrittura, al più sei, senza quella di ora")
    void theChipsAreTheVariantsAlreadyUsed() {
        WorkoutExerciseLog curl = session.addExercise(UUID.randomUUID(), null, "Curl con manubri");
        List<UsedVariant> used = new ArrayList<>();
        Instant last = Instant.parse("2026-12-20T18:00:00Z");
        used.add(new UsedVariant(null, "push down AL cavo", "Con sbarra", last));
        used.add(new UsedVariant(null, "Push down al cavo", "con  sbarra", last.minusSeconds(60)));
        used.add(new UsedVariant(null, "Push down al cavo", "braccio singolo", last.minusSeconds(120)));
        for (int i = 1; i <= 7; i++) {
            used.add(new UsedVariant(null, "Push down al cavo", "presa " + i, last.minusSeconds(200L + i)));
        }
        used.add(new UsedVariant(PUSHDOWN, "Push down al cavo", "del catalogo", last));
        when(sessions.variantsUsed(eq(athlete), any(Pageable.class))).thenReturn(used);
        today.variant("Braccio Singolo");

        var chips = service.variantsUsed(athlete, sessionId);

        assertThat(chips.get(today.getId())).as("one per writing, six at most, and not the one it has now")
                .containsExactly("Con sbarra", "presa 1", "presa 2", "presa 3", "presa 4");
        assertThat(chips).as("an exercise never done in a variant has no chips").doesNotContainKey(curl.getId());
        assertThat(service.variantsUsed(UUID.randomUUID(), sessionId)).as("another athlete reads nothing").isEmpty();
    }
}
