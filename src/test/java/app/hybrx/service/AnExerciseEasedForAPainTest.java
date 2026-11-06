package app.hybrx.service;

import static app.hybrx.service.CatalogLinks.NO_CATALOG;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import app.hybrx.model.TrainingPlan;
import app.hybrx.model.TrainingPlanExercise;
import app.hybrx.model.WorkoutExerciseLog;
import app.hybrx.model.WorkoutSession;
import app.hybrx.model.WorkoutSetLog;
import app.hybrx.repository.TrainingPlanRepository;
import app.hybrx.repository.WorkoutSessionRepository;
import app.hybrx.util.IdGenerator;

/**
 * «Usa 50 kg» cambia solo questo allenamento (lotto 2 del dolore, 06/10). Luca: <i>«"Sì" cambia solo gli allenamenti,
 * non la scheda»</i>. La parte che si rompe senza rumore è la fine: a «Termina» i pesi spuntati si riscrivono nella
 * scheda, e cinquanta chili di un giorno con il ginocchio dolorante diventerebbero la scheda della volta dopo.
 */
class AnExerciseEasedForAPainTest {

    private final UUID athlete = UUID.randomUUID();
    private final UUID planId = UUID.randomUUID();
    private final UUID sessionId = UUID.randomUUID();
    private final GymPain gymPain = mock(GymPain.class);

    private WorkoutSessionService service;
    private WorkoutSessionRepository sessions;
    private TrainingPlan plan;
    private TrainingPlanExercise squat;
    private WorkoutExerciseLog todaySquat;

    @BeforeEach
    void aSquatWithAKneeThatHurts() {
        sessions = mock(WorkoutSessionRepository.class);
        TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(call -> UUID.randomUUID());
        TransactionTemplate transactions = mock(TransactionTemplate.class);
        when(transactions.execute(any())).thenAnswer(call ->
                ((TransactionCallback<?>) call.getArgument(0)).doInTransaction(null));
        GymCoachService coach = mock(GymCoachService.class);
        when(coach.sessionContext(any(WorkoutSession.class))).thenReturn("context");
        when(coach.sessionSummary(any(UUID.class), any(String.class)))
                .thenReturn(app.hybrx.dto.GymCoachReply.unavailable("gym.coach.unavailable"));
        service = new WorkoutSessionService(sessions, plans, ids, coach,
                mock(InAppWorkoutHistory.class), TestClocks.utc(), transactions,
                new LoadProgression(), mock(SelfReportNotes.class),
                mock(DailyCheckInService.class), mock(HeavyLegs.class),
                mock(org.springframework.context.ApplicationEventPublisher.class), NO_CATALOG, gymPain, mock(app.hybrx.service.GymCandidates.class));

        plan = new TrainingPlan(planId, athlete, "Gambe A");
        squat = plan.addExercise(UUID.randomUUID(), "Squat", null);
        for (int i = 0; i < 3; i++) {
            squat.addSet(UUID.randomUUID(), "5", new BigDecimal("62.5"), (short) 120);
        }
        WorkoutSession session = new WorkoutSession(sessionId, athlete, planId, "Gambe A");
        todaySquat = session.addExercise(UUID.randomUUID(), squat.getId(), "Squat");
        for (int i = 0; i < 3; i++) {
            todaySquat.addSet(UUID.randomUUID(), "5", new BigDecimal("62.5"), (short) 120);
        }
        when(sessions.findByIdAndUserId(sessionId, athlete)).thenReturn(Optional.of(session));
        when(plans.findByIdAndUserId(planId, athlete)).thenReturn(Optional.of(plan));
        when(gymPain.keepsNow(any(), any(), any(), any())).thenReturn(Optional.of(new BigDecimal("0.8")));
    }

    private List<BigDecimal> weights() {
        return todaySquat.getSets().stream().map(WorkoutSetLog::getWeightKg).toList();
    }

    @Test
    @DisplayName("«Usa»: le serie da fare a 50, la serie spuntata e quella scritta a mano restano")
    void easingTouchesOnlyTheSetsStillToDo() {
        todaySquat.getSets().get(0).toggle();
        todaySquat.getSets().get(1).update("5", new BigDecimal("55"), (short) 120);

        service.painChoice(athlete, sessionId, todaySquat.getId(), GymPain.Choice.EASE);

        assertThat(weights()).extracting(kg -> kg.stripTrailingZeros().toPlainString())
                .containsExactly("62.5", "55", "50");
        assertThat(todaySquat.getPainEased()).isTrue();
    }

    @Test
    @DisplayName("a «Termina» la scheda resta a 62,5: un esercizio alleggerito non riscrive la scheda")
    void theScheduleKeepsItsLoads() {
        service.painChoice(athlete, sessionId, todaySquat.getId(), GymPain.Choice.EASE);
        todaySquat.getSets().forEach(WorkoutSetLog::toggle);

        service.finish(athlete, sessionId);

        assertThat(squat.getSets()).allSatisfy(set ->
                assertThat(set.getWeightKg()).isEqualByComparingTo("62.5"));
    }

    /**
     * Fatto più leggero a mano sotto l'avviso, senza premere «Usa» (06/11, Davide: «se una scheda viene alleggerita non deve
     * venire salvata così per le prossime volte ma solo per quella»): a «Termina» la scheda resta a 62,5, e l'esercizio è
     * alleggerito. Fatto al carico della scheda, invece, la scheda impara come sempre.
     */
    @Test
    @DisplayName("alleggerito a mano sotto un dolore: la scheda resta a 62,5; al carico pieno impara come sempre")
    void aLoadLoweredByHandUnderPainStaysOffThePlan() {
        when(gymPain.linesUnderPain(any(), anyCollection(), any())).thenReturn(Set.of(squat.getId()));
        todaySquat.getSets().forEach(set -> {
            set.update("5", new BigDecimal("50"), (short) 120);
            set.toggle();
        });

        service.finish(athlete, sessionId);

        assertThat(squat.getSets()).allSatisfy(set -> assertThat(set.getWeightKg()).isEqualByComparingTo("62.5"));
        assertThat(todaySquat.getPainEased()).isTrue();
    }

    @Test
    @DisplayName("sotto un dolore ma al carico della scheda, o più: la scheda impara")
    void theFullLoadUnderPainStillTeachesThePlan() {
        when(gymPain.linesUnderPain(any(), anyCollection(), any())).thenReturn(Set.of(squat.getId()));
        todaySquat.getSets().forEach(set -> {
            set.update("5", new BigDecimal("65"), (short) 120);
            set.toggle();
        });

        service.finish(athlete, sessionId);

        assertThat(squat.getSets()).allSatisfy(set -> assertThat(set.getWeightKg()).isEqualByComparingTo("65"));
        assertThat(todaySquat.getPainEased()).isNull();
    }

    @Test
    @DisplayName("la scheda senza chili, fatta sotto un dolore: i chili di oggi non entrano nella scheda")
    void anEmptyPlanDoesNotLearnFromAPainfulDay() {
        TrainingPlanExercise bench = plan.addExercise(UUID.randomUUID(), "Panca", null);
        bench.addSet(UUID.randomUUID(), "5", null, (short) 180);
        WorkoutExerciseLog todayBench = todaySquat.getSession().addExercise(UUID.randomUUID(), bench.getId(), "Panca");
        todayBench.addSet(UUID.randomUUID(), "5", null, (short) 180);
        todayBench.getSets().get(0).update("5", new BigDecimal("40"), (short) 180);
        todayBench.getSets().get(0).toggle();
        when(gymPain.linesUnderPain(any(), anyCollection(), any())).thenReturn(Set.of(bench.getId()));

        service.finish(athlete, sessionId);

        assertThat(bench.getSets().get(0).getWeightKg()).isNull();
    }

    /**
     * Un esercizio aggiunto durante la seduta non ha voce di scheda: a «Termina» sotto un dolore il controllo chiedeva al
     * {@code Set} immutabile se conteneva {@code null}, e la seduta non si chiudeva (500 in produzione, 06/11).
     */
    @Test
    @DisplayName("sotto un dolore, un esercizio aggiunto durante la seduta non impedisce «Termina»")
    void anAddedExerciseDoesNotStopTheFinish() {
        WorkoutExerciseLog added = todaySquat.getSession().addExercise(UUID.randomUUID(), null, "Plank");
        added.addSet(UUID.randomUUID(), "30", null, (short) 60);
        when(gymPain.linesUnderPain(any(), anyCollection(), any())).thenReturn(Set.of(squat.getId()));

        service.finish(athlete, sessionId);

        assertThat(added.getPainEased()).isNull();
    }

    /**
     * «Abbassa» dove la scheda non ha chili (06/11, Davide: «indica di quanto abbassare (es: -8kg / -3 rep)», e «applico le
     * modifiche?»): le serie da fare prendono il carico dell'ultima volta alleggerito, e a corpo libero scendono le
     * ripetizioni. Una serie fatta, o scritta a mano, resta com'è.
     */
    @Test
    @DisplayName("«Abbassa» senza chili: i chili dall'ultima volta alleggeriti; a corpo libero meno ripetizioni")
    void loweringWithoutLoadsUsesLastTimeOrTheReps() {
        WorkoutSession session = new WorkoutSession(UUID.randomUUID(), athlete, planId, "Test");
        WorkoutExerciseLog empty = session.addExercise(UUID.randomUUID(), UUID.randomUUID(), "Squat");
        empty.addSet(UUID.randomUUID(), "5", null, (short) 180);
        empty.addSet(UUID.randomUUID(), "5", null, (short) 180);
        empty.addSet(UUID.randomUUID(), "5", null, (short) 180);
        empty.getSets().get(0).toggle();
        empty.getSets().get(1).update("5", new BigDecimal("70"), (short) 180);

        empty.easeForPain(new BigDecimal("0.8"), new BigDecimal("100"), false);

        assertThat(empty.getSets()).extracting(WorkoutSetLog::getWeightKg)
                .as("la fatta resta, quella scritta a mano resta, la terza prende 80").containsExactly(null,
                        new BigDecimal("70"), new BigDecimal("80.0"));
        assertThat(empty.getPainEased()).isTrue();

        WorkoutExerciseLog pushUps = session.addExercise(UUID.randomUUID(), UUID.randomUUID(), "Piegamenti");
        pushUps.addSet(UUID.randomUUID(), "15", null, (short) 60);
        pushUps.addSet(UUID.randomUUID(), "8-10", null, (short) 60);
        pushUps.easeForPain(new BigDecimal("0.8"), null, true);
        assertThat(pushUps.getSets()).extracting(WorkoutSetLog::getReps)
                .as("15 diventa 12; «8-10» non è un numero e resta").containsExactly("12", "8-10");
    }

    @Test
    @DisplayName("«Rimetti» torna a 62,5 sulle serie da fare, e l'esercizio resta fuori dalla scheda")
    void restoringPutsTheLoadBackButNotThePlan() {
        service.painChoice(athlete, sessionId, todaySquat.getId(), GymPain.Choice.EASE);
        todaySquat.getSets().get(0).toggle();

        service.painChoice(athlete, sessionId, todaySquat.getId(), GymPain.Choice.RESTORE);

        assertThat(weights()).extracting(kg -> kg.stripTrailingZeros().toPlainString())
                .containsExactly("50", "62.5", "62.5");
        assertThat(todaySquat.countsForThePlan()).as("la prima serie è stata fatta a 50").isFalse();
    }

    @Test
    @DisplayName("«Tieni» si ricorda; senza un dolore aperto «Usa» non cambia niente")
    void keepingIsRememberedAndNoPainEasesNothing() {
        service.painChoice(athlete, sessionId, todaySquat.getId(), GymPain.Choice.KEEP);
        assertThat(todaySquat.getPainEased()).isFalse();
        assertThat(todaySquat.countsForThePlan()).isTrue();

        when(gymPain.keepsNow(any(), any(), any(), any())).thenReturn(Optional.empty());
        service.painChoice(athlete, sessionId, todaySquat.getId(), GymPain.Choice.EASE);
        assertThat(weights()).allSatisfy(kg -> assertThat(kg).isEqualByComparingTo("62.5"));
        assertThat(todaySquat.getPainEased()).isFalse();
    }

    @Test
    @DisplayName("all'inizio l'aumento del coach non si applica a un esercizio che carica la zona che fa male")
    void theRaiseIsNotAppliedUnderPain() {
        squat.setCoachRaiseStep(new BigDecimal("2.5"));
        when(gymPain.linesUnderPain(any(), anyCollection(), any())).thenReturn(Set.of(squat.getId()));
        when(sessions.findByUserIdAndFinishedAtIsNullOrderByStartedAtDesc(any(), any())).thenReturn(List.of());
        when(sessions.save(any(WorkoutSession.class))).thenAnswer(call -> call.getArgument(0));
        org.mockito.ArgumentCaptor<WorkoutSession> saved = org.mockito.ArgumentCaptor.forClass(WorkoutSession.class);

        service.start(athlete, planId);

        org.mockito.Mockito.verify(sessions).save(saved.capture());
        WorkoutExerciseLog started = saved.getValue().getExercises().get(0);
        assertThat(started.wasRaisedByCoach()).isFalse();
        assertThat(started.getSets().get(0).getWeightKg()).isEqualByComparingTo("62.5");
    }

    @Test
    @DisplayName("un'azione che non è delle tre, o la seduta di un'altra atleta, non cambiano niente")
    void anUnknownActionOrAStrangersSessionChangesNothing() {
        service.painChoice(athlete, sessionId, todaySquat.getId(), null);
        service.painChoice(UUID.randomUUID(), sessionId, todaySquat.getId(), GymPain.Choice.EASE);

        assertThat(weights()).allSatisfy(kg -> assertThat(kg).isEqualByComparingTo("62.5"));
        assertThat(todaySquat.getPainEased()).isNull();
    }
}

