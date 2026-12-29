package app.myono.service;

import static app.myono.service.CatalogLinks.NO_CATALOG;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanExercise;
import app.myono.model.WorkoutExerciseLog;
import app.myono.model.WorkoutSession;
import app.myono.model.WorkoutSetLog;
import app.myono.repository.TrainingPlanRepository;
import app.myono.repository.WorkoutSessionRepository;
import app.myono.util.IdGenerator;

/**
 * <b>«Memorizza per prossime sedute»: la serie o l'esercizio nuovo entra nella scheda.</b>
 *
 * <p>29/09: <i>«un testo piccolo "memorizza per prossime sedute" con una spunta [...] che appare solo
 * quando aggiungo una serie in più a un esercizio già presente o quando aggiungo un esercizio nuovo,
 * che se spuntata memorizza la serie o l'esercizio (come con gli incrementi di carico) e inserisce
 * nella scheda da quel momento in poi»</i>. Come gli incrementi: quando l'allenamento si chiude, e
 * solo le serie fatte.
 */
class KeepItForNextTimeTest {

    private final UUID athlete = UUID.randomUUID();
    private final UUID planId = UUID.randomUUID();
    private final UUID sessionId = UUID.randomUUID();

    private WorkoutSessionService service;
    private WorkoutSession session;
    private TrainingPlan plan;
    private TrainingPlanExercise bench;
    private WorkoutExerciseLog todayBench;

    @BeforeEach
    void aBenchDay() {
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
        service = new WorkoutSessionService(sessions, plans, ids, coach,
                mock(InAppWorkoutHistory.class), TestClocks.utc(), transactions,
                new LoadProgression(), mock(SelfReportNotes.class),
                mock(DailyCheckInService.class), mock(HeavyLegs.class),
                mock(org.springframework.context.ApplicationEventPublisher.class), NO_CATALOG, org.mockito.Mockito.mock(GymPain.class), mock(app.myono.service.GymCandidates.class));

        plan = new TrainingPlan(planId, athlete, "Push Day");
        bench = plan.addExercise(UUID.randomUUID(), "Panca piana", null);
        bench.addSet(UUID.randomUUID(), "8", new BigDecimal("80"), (short) 90);

        session = new WorkoutSession(sessionId, athlete, planId, "Push Day");
        todayBench = session.addExercise(UUID.randomUUID(), bench.getId(), "Panca piana");
        todayBench.addSet(UUID.randomUUID(), "8", new BigDecimal("80"), (short) 90);

        when(sessions.findByIdAndUserId(sessionId, athlete)).thenReturn(Optional.of(session));
        when(plans.findByIdAndUserId(planId, athlete)).thenReturn(Optional.of(plan));
    }

    /** Una serie in piu' sulla panca, scritta 6 × 80 e spuntata. */
    private WorkoutSetLog aFourthSetDone() {
        assertThat(service.addSet(athlete, sessionId, todayBench.getId(), false)).isTrue();
        WorkoutSetLog extra = todayBench.getSets().get(1);
        extra.update("6", new BigDecimal("80"), (short) 90);
        extra.toggle();
        todayBench.getSets().get(0).toggle();
        return extra;
    }

    @Test
    @DisplayName("una serie aggiunta a un esercizio della scheda e' segnata, e fa comparire «Memorizza»")
    void anAddedSetOffersToKeep() {
        assertThat(todayBench.offersToKeep()).as("niente di nuovo, niente riga").isFalse();

        service.addSet(athlete, sessionId, todayBench.getId(), false);

        assertThat(todayBench.getSets().get(1).isAddedDuringSession()).isTrue();
        assertThat(todayBench.getSets().get(0).isAddedDuringSession()).isFalse();
        assertThat(todayBench.offersToKeep()).isTrue();
    }

    @Test
    @DisplayName("spuntata: alla chiusura la serie fatta entra in fondo all'esercizio della scheda")
    void aKeptSetJoinsTheSchedule() {
        aFourthSetDone();
        service.keepInPlan(athlete, sessionId, todayBench.getId(), true);

        service.finish(athlete, sessionId);

        assertThat(bench.getSets()).hasSize(2);
        assertThat(bench.getSets().get(1).getReps()).isEqualTo("6");
        assertThat(bench.getSets().get(1).getWeightKg()).isEqualByComparingTo("80");
    }

    @Test
    @DisplayName("non spuntata: la serie in piu' resta di questa seduta")
    void anUnkeptSetStaysInTheWorkout() {
        aFourthSetDone();

        service.finish(athlete, sessionId);

        assertThat(bench.getSets()).hasSize(1);
    }

    @Test
    @DisplayName("spuntata ma la serie non e' fatta: non entra, come per i carichi")
    void aSetNotDoneIsNotKept() {
        service.addSet(athlete, sessionId, todayBench.getId(), false);
        service.keepInPlan(athlete, sessionId, todayBench.getId(), true);

        service.finish(athlete, sessionId);

        assertThat(bench.getSets()).hasSize(1);
    }

    @Test
    @DisplayName("un esercizio nuovo, spuntato: alla chiusura entra nella scheda con le serie fatte")
    void aKeptExerciseJoinsTheSchedule() {
        UUID id = service.addExercise(athlete, sessionId).orElseThrow();
        WorkoutExerciseLog curl = session.exercise(id).orElseThrow();
        service.addSet(athlete, sessionId, id, false);
        curl.rename("Curl");
        curl.getSets().get(0).update("12", new BigDecimal("10"), (short) 60);
        curl.getSets().get(0).toggle();
        assertThat(curl.offersToKeep()).isTrue();
        service.keepInPlan(athlete, sessionId, id, true);

        service.finish(athlete, sessionId);

        assertThat(plan.getExercises()).hasSize(2);
        TrainingPlanExercise kept = plan.getExercises().get(1);
        assertThat(kept.getName()).isEqualTo("Curl");
        assertThat(kept.getSets()).as("solo la serie fatta, non la riga vuota").hasSize(1);
        assertThat(curl.getPlanExerciseId()).isEqualTo(kept.getId());
        assertThat(curl.isAddedDuringSession()).as("nello storico resta nato in palestra").isTrue();
    }

    @Test
    @DisplayName("un esercizio nuovo non spuntato resta di questa seduta")
    void anUnkeptExerciseStaysInTheWorkout() {
        UUID id = service.addExercise(athlete, sessionId).orElseThrow();
        session.exercise(id).orElseThrow().getSets().get(0).update("12", new BigDecimal("10"), (short) 60);
        session.exercise(id).orElseThrow().getSets().get(0).toggle();

        service.finish(athlete, sessionId);

        assertThat(plan.getExercises()).hasSize(1);
    }

    @Test
    @DisplayName("«Braccio singolo» spuntato in seduta resta sulla scheda, e tolto se ne va")
    void oneSideIsRememberedByTheSchedule() {
        service.singleLimb(athlete, sessionId, todayBench.getId(), true);
        assertThat(todayBench.isSingleLimb()).isTrue();
        assertThat(bench.isSingleLimb()).as("la prossima «Esegui» parte già così").isTrue();

        service.singleLimb(athlete, sessionId, todayBench.getId(), false);
        assertThat(bench.isSingleLimb()).isFalse();
    }

    @Test
    @DisplayName("su un esercizio sostituito per oggi la casella resta della seduta")
    void aSwapForTodayKeepsItsBox() {
        todayBench.replaceWith("Panca con manubri");
        service.singleLimb(athlete, sessionId, todayBench.getId(), true);

        assertThat(todayBench.isSingleLimb()).isTrue();
        assertThat(bench.isSingleLimb()).as("la scheda ha ancora la panca piana").isFalse();
    }

    @Test
    @DisplayName("un esercizio aggiunto e memorizzato porta nella scheda un lato alla volta, la variante e il gruppo")
    void anAddedExerciseIsKeptAsItWasDone() {
        WorkoutExerciseLog added = session.addExercise(UUID.randomUUID(), null, "Spinta strana");
        added.addSet(UUID.randomUUID(), "10", new BigDecimal("20"), (short) 90).toggle();
        added.singleLimb(true);
        added.variant("con sbarra");
        added.muscle("CHEST");
        service.keepInPlan(athlete, sessionId, added.getId(), true);

        service.finish(athlete, sessionId);

        TrainingPlanExercise kept = plan.getExercises().get(1);
        assertThat(kept.isSingleLimb()).isTrue();
        assertThat(kept.getVariant()).isEqualTo("con sbarra");
        assertThat(kept.getMuscle()).isEqualTo("CHEST");
    }

    @Test
    @DisplayName("la spunta non si scrive dove la riga non c'e'")
    void theTickNeedsTheRow() {
        service.keepInPlan(athlete, sessionId, todayBench.getId(), true);

        assertThat(todayBench.isKeptInPlan()).isFalse();
    }
}
