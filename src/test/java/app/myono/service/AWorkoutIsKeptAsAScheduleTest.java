package app.myono.service;

import static app.myono.service.CatalogLinks.NO_CATALOG;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import app.myono.dto.KeepOffer;
import app.myono.dto.WorkoutStart;
import app.myono.model.ExerciseLoad;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanExercise;
import app.myono.model.WorkoutExerciseLog;
import app.myono.model.WorkoutExerciseLog.SetFigures;
import app.myono.model.WorkoutSession;
import app.myono.repository.TrainingPlanRepository;
import app.myono.repository.WorkoutSessionRepository;
import app.myono.util.IdGenerator;

/**
 * <b>«Palestra libera» e «Salva come scheda»</b> (14/11, da un tester, approvate da Luca): <i>«ogni tanto mi alleno con il
 * coach, sarebbe bello avere la possibilità di scrivere l'allenamento mentre lo faccio [...] senza la scheda già
 * impostata»</i>, e <i>«così facendo ogni volta dovrei eliminare quella scheda per crearne una nuova»</i>.
 *
 * <p>Quello che si rompe senza rumore: una seduta libera che a «Termina» si chiude senza chiedere, una scheda cambiata che
 * chiede quando non è cambiata (le gambe pesanti, un «Solo oggi» già detto), una scheda nuova con le serie sbagliate, e una
 * seduta libera che, diventata la scheda, a «Termina» le riscrive le serie una seconda volta.
 */
class AWorkoutIsKeptAsAScheduleTest {

    private final UUID athlete = UUID.randomUUID();
    private final UUID sessionId = UUID.randomUUID();
    private final UUID planId = UUID.randomUUID();

    private WorkoutSessionService service;
    private WorkoutSessionRepository sessions;
    private TrainingPlanRepository plans;

    @BeforeEach
    void setUp() {
        sessions = mock(WorkoutSessionRepository.class);
        plans = mock(TrainingPlanRepository.class);
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(call -> UUID.randomUUID());
        TransactionTemplate transactions = mock(TransactionTemplate.class);
        when(transactions.execute(any())).thenAnswer(call ->
                ((TransactionCallback<?>) call.getArgument(0)).doInTransaction(null));
        service = new WorkoutSessionService(sessions, plans, ids, mock(GymCoachService.class),
                mock(InAppWorkoutHistory.class), TestClocks.utc(), transactions, new LoadProgression(),
                mock(SelfReportNotes.class), mock(DailyCheckInService.class), mock(HeavyLegs.class),
                mock(org.springframework.context.ApplicationEventPublisher.class), CatalogLinks.on(
                        new ExerciseCatalog(app.myono.TestJson.mapper())),
                mock(GymPain.class), new GymCandidates(new ExerciseCatalog(app.myono.TestJson.mapper())));
    }

    private WorkoutSession found(WorkoutSession session) {
        when(sessions.findByIdAndUserId(session.getId(), athlete)).thenReturn(Optional.of(session));
        return session;
    }

    /** Una seduta libera: la panca con tre serie, due spuntate, e il crunch con una serie scritta e non spuntata. */
    private WorkoutSession libera() {
        WorkoutSession session = found(new WorkoutSession(sessionId, athlete, null, "Palestra libera"));
        WorkoutExerciseLog bench = session.addExercise(UUID.randomUUID(), null, "Panca piana");
        for (String kg : List.of("40", "42.5", "45")) {
            bench.addEmptySet(UUID.randomUUID()).update("8", new BigDecimal(kg), (short) 90);
        }
        bench.getSets().get(0).toggle();
        bench.getSets().get(1).toggle();
        session.addExercise(UUID.randomUUID(), null, "Crunch").addEmptySet(UUID.randomUUID()).update("20", null, (short) 45);
        return session;
    }

    @Test
    @DisplayName("una seduta libera nasce vuota, senza scheda, e uno alla volta come «Esegui»")
    void aFreeGymStartsEmpty() {
        when(sessions.findByUserIdAndFinishedAtIsNullOrderByStartedAtDesc(any(), any())).thenReturn(List.of());
        WorkoutStart start = service.startFree(athlete, "Palestra libera");

        assertThat(start.started()).isTrue();
        ArgumentCaptor<WorkoutSession> saved = ArgumentCaptor.forClass(WorkoutSession.class);
        verify(sessions).save(saved.capture());
        assertThat(saved.getValue().getPlanId()).isNull();
        assertThat(saved.getValue().getPlanName()).isEqualTo("Palestra libera");
        assertThat(saved.getValue().getExercises()).isEmpty();

        WorkoutSession open = new WorkoutSession(UUID.randomUUID(), athlete, planId, "Giorno 1");
        when(sessions.findByUserIdAndFinishedAtIsNullOrderByStartedAtDesc(any(), any())).thenReturn(List.of(open));
        WorkoutStart blocked = service.startFree(athlete, "Palestra libera");
        assertThat(blocked.started()).isFalse();
        assertThat(blocked.blockedBy().id()).isEqualTo(open.getId());
    }

    /**
     * Il tetto delle sedute del giorno e il disco valgono anche per la «Palestra libera» (14/11): «Termina» libera il posto,
     * e senza un giro Palestra libera-Termina scriveva sedute senza fine, come faceva «Esegui».
     */
    @Test
    @DisplayName("libera: il tetto delle sedute del giorno la ferma, e non si salva niente")
    void aFreeGymCountsAgainstTheDailyStarts() {
        when(sessions.findByUserIdAndFinishedAtIsNullOrderByStartedAtDesc(any(), any())).thenReturn(List.of());
        WorkoutStarts starts = mock(WorkoutStarts.class);
        when(starts.refusal(eq(athlete), org.mockito.ArgumentMatchers.anyInt())).thenReturn("workout.start.tooMany");
        service.setStarts(starts);

        WorkoutStart refused = service.startFree(athlete, "Palestra libera");

        assertThat(refused.started()).isFalse();
        assertThat(refused.refusalKey()).isEqualTo("workout.start.tooMany");
        verify(sessions, org.mockito.Mockito.never()).save(any(WorkoutSession.class));
    }

    @Test
    @DisplayName("libera: chiede di tenerla, con le serie spuntate - o tutte quelle scritte se non ce n'è una - e i due nomi")
    void aFreeGymOffersToKeepIt() {
        WorkoutSession session = libera();
        session.addExercise(UUID.randomUUID(), null, TrainingPlanService.NEW_EXERCISE_NAME).addEmptySet(UUID.randomUUID());

        KeepOffer offer = service.keepOffer(athlete, sessionId).orElseThrow();

        assertThat(offer.free()).isTrue();
        assertThat(offer.exercises()).as("la carta «Nuovo esercizio» lasciata com'era non entra")
                .extracting(KeepOffer.Kept::name).containsExactly("Panca piana", "Crunch");
        assertThat(offer.exercises().get(0).sets()).as("le due spuntate").containsExactly(
                new SetFigures("8", new BigDecimal("40"), (short) 90), new SetFigures("8", new BigDecimal("42.5"), (short) 90));
        assertThat(offer.exercises().get(1).sets()).as("nessuna spuntata: quella scritta")
                .containsExactly(new SetFigures("20", null, (short) 45));
        assertThat(offer.sets()).isEqualTo(3);
        assertThat(offer.proposedName()).isEqualTo("Panca piana + Crunch");
        assertThat(offer.exerciseNames("e")).isEqualTo("Panca piana e Crunch");

        WorkoutSession empty = found(new WorkoutSession(sessionId, athlete, null, "Palestra libera"));
        empty.addExercise(UUID.randomUUID(), null, TrainingPlanService.NEW_EXERCISE_NAME).addEmptySet(UUID.randomUUID());
        assertThat(service.keepOffer(athlete, sessionId)).as("niente da tenere: «Termina» chiude").isEmpty();
    }

    /** «Giorno 1»: la panca della scheda, e lo squat con l'alternativa delle gambe pesanti. */
    private TrainingPlan giorno1() {
        TrainingPlan plan = new TrainingPlan(planId, athlete, "Giorno 1");
        plan.addExercise(UUID.randomUUID(), "Panca piana", null).addSet(UUID.randomUUID(), "8", new BigDecimal("60"),
                (short) 90);
        TrainingPlanExercise squat = plan.addExercise(UUID.randomUUID(), "Squat", null);
        squat.addSet(UUID.randomUUID(), "6", new BigDecimal("100"), (short) 120);
        squat.read("Squat", ExerciseLoad.HEAVY_LEGS, "Leg press", null);
        when(plans.findByIdAndUserId(planId, athlete)).thenReturn(Optional.of(plan));
        return plan;
    }

    private WorkoutSession ofThePlan(TrainingPlan plan) {
        WorkoutSession session = found(new WorkoutSession(sessionId, athlete, planId, plan.getName()));
        plan.getExercises().forEach(line -> {
            WorkoutExerciseLog row = session.addExercise(UUID.randomUUID(), line.getId(), line.getName());
            line.getSets().forEach(set -> row.addSet(UUID.randomUUID(), set.getReps(), set.getWeightKg(), set.getRestSeconds()));
        });
        return session;
    }

    @Test
    @DisplayName("una scheda non cambiata non chiede; un esercizio aggiunto e fatto, o uno sostituito, sì")
    void aChangedScheduleOffers() {
        TrainingPlan plan = giorno1();
        WorkoutSession session = ofThePlan(plan);
        assertThat(service.keepOffer(athlete, sessionId)).as("com'era").isEmpty();

        WorkoutExerciseLog crunch = session.addExercise(UUID.randomUUID(), null, "Crunch");
        crunch.addEmptySet(UUID.randomUUID()).update("20", null, (short) 45);
        assertThat(service.keepOffer(athlete, sessionId)).as("aggiunto e non fatto: «Aggiorna» non lo terrebbe").isEmpty();

        crunch.getSets().get(0).toggle();
        KeepOffer offer = service.keepOffer(athlete, sessionId).orElseThrow();
        assertThat(offer.free()).isFalse();
        assertThat(offer.planName()).isEqualTo("Giorno 1");
        assertThat(offer.added()).containsExactly("Crunch");
        assertThat(offer.replaced()).isEmpty();
        assertThat(offer.proposedName()).isEqualTo("Giorno 1 + Crunch");
        assertThat(offer.exercises()).as("la scheda nuova è tutta la seduta").extracting(KeepOffer.Kept::name)
                .containsExactly("Panca piana", "Squat", "Crunch");

        WorkoutExerciseLog bench = session.getExercises().get(0);
        bench.replaceWith("Panca inclinata");
        KeepOffer both = service.keepOffer(athlete, sessionId).orElseThrow();
        assertThat(both.replaced()).containsExactly(new KeepOffer.Replaced("Panca inclinata", "Panca piana"));
        assertThat(both.replacedNames("{0} al posto di {1}", "e")).isEqualTo("Panca inclinata al posto di Panca piana");
    }

    @Test
    @DisplayName("le gambe pesanti e un «Solo oggi» già detto non sono una scheda cambiata")
    void aDecisionForTodayIsNotAChange() {
        WorkoutSession session = ofThePlan(giorno1());
        session.getExercises().get(1).replaceWith("Leg press");
        assertThat(service.keepOffer(athlete, sessionId)).as("l'alternativa più leggera della voce").isEmpty();

        WorkoutExerciseLog bench = session.getExercises().get(0);
        bench.replaceWith("Panca inclinata");
        bench.answerPastSwap(WorkoutExerciseLog.PastSwapAnswer.TODAY);
        assertThat(service.keepOffer(athlete, sessionId)).as("«Solo oggi» sopra la carta").isEmpty();
    }

    @Test
    @DisplayName("«Aggiorna»: l'aggiunto prende «Memorizza», il sostituito torna come «per sempre», anche concluso")
    void updateGoesThroughTheTwoWaysThatWereThere() {
        WorkoutSession session = ofThePlan(giorno1());
        WorkoutExerciseLog crunch = session.addExercise(UUID.randomUUID(), null, "Crunch");
        crunch.addEmptySet(UUID.randomUUID()).update("20", null, (short) 45);
        crunch.getSets().get(0).toggle();
        WorkoutExerciseLog bench = session.getExercises().get(0);
        bench.replaceWith("Panca inclinata");
        bench.getSets().forEach(set -> set.toggle());
        bench.conclude(Instant.now());

        List<WorkoutSessionService.PlanChange> changes = service.keepChangesInThePlan(athlete, sessionId);

        assertThat(crunch.isKeptInPlan()).isTrue();
        assertThat(changes).hasSize(1);
        assertThat(changes.get(0).exerciseLogId()).isEqualTo(bench.getId());
        assertThat(changes.get(0).good().planExerciseId()).isEqualTo(bench.getPlanExerciseId());
        assertThat(changes.get(0).good().name()).isEqualTo("Panca inclinata");

        service.keptInThePlan(athlete, sessionId, bench.getId());
        assertThat(bench.getReplacedFrom()).as("concluso, ma la riga diventa la voce").isNull();
        assertThat(bench.countsForThePlan()).isTrue();
    }

    @Test
    @DisplayName("la seduta libera diventa la prima della scheda nuova, e «Termina» non le riscrive le serie")
    void theFreeWorkoutBecomesThePlan() {
        WorkoutSession session = libera();
        KeepOffer offer = service.keepOffer(athlete, sessionId).orElseThrow();
        TrainingPlan written = new TrainingPlan(planId, athlete, "Petto e addome");
        Map<UUID, UUID> lines = new java.util.HashMap<>();
        for (KeepOffer.Kept kept : offer.exercises()) {
            TrainingPlanExercise line = written.addExercise(UUID.randomUUID(), kept.name(), null);
            kept.sets().forEach(set -> line.addSet(UUID.randomUUID(), set.reps(), set.weightKg(), set.restSeconds()));
            lines.put(kept.exerciseLogId(), line.getId());
        }
        when(plans.findByIdAndUserId(planId, athlete)).thenReturn(Optional.of(written));

        when(sessions.adoptPlan(sessionId, athlete, planId, "Petto e addome")).thenReturn(1);
        assertThat(service.becomesThePlan(athlete, sessionId, planId, "Petto e addome", lines)).isTrue();
        verify(sessions).adoptPlan(sessionId, athlete, planId, "Petto e addome");
        assertThat(session.getExercises()).allMatch(row -> lines.get(row.getId()).equals(row.getPlanExerciseId()));
        verify(sessions, never()).save(any());

        // Un doppio invio: la seduta è già della scheda del primo, e l'UPDATE condizionato non tocca niente.
        when(sessions.adoptPlan(sessionId, athlete, planId, "Petto e addome")).thenReturn(0);
        assertThat(service.becomesThePlan(athlete, sessionId, planId, "Petto e addome", lines))
                .as("una volta sola, da niente a una scheda").isFalse();
        // Che «Termina» non riscriva le serie una seconda volta lo dice AFreeGymBecomesItsScheduleIT, con la seduta vera.
    }

    @Test
    @DisplayName("«Memorizza per prossime sedute» non vale su una seduta libera, anche chiesta a mano")
    void aFreeGymKeepsNothingInAPlanItHasNot() {
        WorkoutSession session = libera();
        WorkoutExerciseLog bench = session.getExercises().get(0);

        service.keepInPlan(athlete, sessionId, bench.getId(), true);

        assertThat(bench.isKeptInPlan()).as("la scheda nuova riceverebbe le serie due volte").isFalse();
    }

    @Test
    @DisplayName("«Solo per oggi» toglie le spunte «Memorizza»: la scheda resta com'era, come dice il foglio")
    void onlyForTodayLeavesThePlanAsItWas() {
        TrainingPlan plan = giorno1();
        WorkoutSession session = ofThePlan(plan);
        WorkoutExerciseLog crunch = session.addExercise(UUID.randomUUID(), null, "Crunch");
        crunch.addEmptySet(UUID.randomUUID()).update("20", null, (short) 45);
        crunch.getSets().get(0).toggle();
        crunch.keepInPlan(true);

        service.onlyForToday(athlete, sessionId);
        assertThat(crunch.isKeptInPlan()).isFalse();
        assertThat(service.finish(athlete, sessionId)).isTrue();
        assertThat(plan.getExercises()).as("Crunch non entra in «Giorno 1»").extracting(TrainingPlanExercise::getName)
                .containsExactly("Panca piana", "Squat");
    }

    @Test
    @DisplayName("«Salva come scheda nuova»: la scheda di partenza non impara niente, né carichi né esercizi")
    void aNewPlanLeavesTheOriginalAlone() {
        TrainingPlan plan = giorno1();
        WorkoutSession session = ofThePlan(plan);
        WorkoutExerciseLog bench = session.getExercises().get(0);
        bench.getSets().get(0).update("8", new BigDecimal("70"), (short) 90);
        bench.getSets().get(0).toggle();
        WorkoutExerciseLog crunch = session.addExercise(UUID.randomUUID(), null, "Crunch");
        crunch.addEmptySet(UUID.randomUUID()).update("20", null, (short) 45);
        crunch.getSets().get(0).toggle();
        crunch.keepInPlan(true);

        assertThat(service.finish(athlete, sessionId, false)).isTrue();

        assertThat(plan.getExercises()).extracting(TrainingPlanExercise::getName).containsExactly("Panca piana", "Squat");
        assertThat(plan.getExercises().get(0).getSets().get(0).getWeightKg()).as("i 60 di prima, non i 70 di oggi")
                .isEqualByComparingTo("60");
    }

    @Test
    @DisplayName("una scheda che non è dell'atleta non diventa la scheda della seduta")
    void notSomebodyElsesPlan() {
        WorkoutSession session = libera();
        when(plans.findByIdAndUserId(planId, athlete)).thenReturn(Optional.empty());

        assertThat(service.becomesThePlan(athlete, sessionId, planId, "Petto", Map.of())).isFalse();
        assertThat(session.getPlanId()).isNull();
        verify(sessions, never()).save(any());
    }

    @Test
    @DisplayName("la scheda nuova ha gli esercizi e le serie di oggi, e niente oltre il tetto delle schede")
    void theNewPlanHasTodaysSets() {
        TrainingPlanRepository repository = mock(TrainingPlanRepository.class);
        TrainingPlanService writer = new TrainingPlanService(repository, new IdGenerator(), new RestPeriod(),
                mock(org.springframework.context.ApplicationEventPublisher.class), NO_CATALOG, CatalogLinks.NO_SWAPS,
                CatalogLinks.NO_HISTORY, mock(app.myono.repository.MacroCycleDayRepository.class));
        UUID bench = UUID.randomUUID();
        List<KeepOffer.Kept> today = List.of(new KeepOffer.Kept(bench, "panca piana", null,
                List.of(new SetFigures("8", new BigDecimal("40"), (short) 90),
                        new SetFigures("6", new BigDecimal("45"), (short) 120))));

        TrainingPlanService.FromWorkout created = writer.createFromWorkout(athlete, "Petto e addome", today).orElseThrow();

        ArgumentCaptor<TrainingPlan> saved = ArgumentCaptor.forClass(TrainingPlan.class);
        verify(repository).save(saved.capture());
        TrainingPlan plan = saved.getValue();
        assertThat(plan.getName()).isEqualTo("Petto e addome");
        assertThat(plan.isMyonoWrote()).as("in «Le tue schede»").isFalse();
        assertThat(plan.getExercises()).extracting(TrainingPlanExercise::getName).containsExactly("Panca piana");
        assertThat(plan.getExercises().get(0).getSets()).extracting(set -> set.getReps() + "×" + set.getWeightKg()
                + "/" + set.getRestSeconds()).containsExactly("8×40/90", "6×45/120");
        assertThat(created.lines()).containsEntry(bench, plan.getExercises().get(0).getId());

        when(repository.countByUserIdAndFromWorkoutIsNull(athlete)).thenReturn(50L);
        assertThat(writer.createFromWorkout(athlete, "Un'altra", today)).as("al tetto").isEmpty();
    }
}
