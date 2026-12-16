package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.support.ReloadableResourceBundleMessageSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import app.myono.dto.RunSteps;
import app.myono.dto.UniformBlocks;
import app.myono.model.SportType;
import app.myono.model.TrainingPlan;
import app.myono.model.WorkoutBlockRep;
import app.myono.model.WorkoutSession;
import app.myono.repository.TrainingPlanRepository;
import app.myono.repository.WorkoutSessionRepository;
import app.myono.util.IdGenerator;

/**
 * Le ripetute dal vivo (lotto 2, 12/10): i numeri delle serie arrivano dal telefono e non sono fidati. Il server rilegge la
 * scheda dell'atleta, controlla ogni serie con la corsa intera, e scrive la seduta con i blocchi della scheda; una scheda
 * cambiata a meta' salva i totali senza le serie.
 */
class LiveIntervalsAreCheckedSetBySetTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-10-12T18:00:00Z");

    private final WorkoutSessionRepository sessions = mock(WorkoutSessionRepository.class);
    private final TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
    private final InAppWorkoutHistory history = mock(InAppWorkoutHistory.class);
    private final LiveWorkoutService live = new LiveWorkoutService(sessions, plans, history, new IdGenerator(),
            new TransactionTemplate(mock(PlatformTransactionManager.class)), bundle());

    private static ReloadableResourceBundleMessageSource bundle() {
        ReloadableResourceBundleMessageSource source = new ReloadableResourceBundleMessageSource();
        source.setBasename("classpath:messages");
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        return source;
    }

    /** Cinquanta minuti, 10 km, finiti cinque minuti fa, sull'orologio del server. */
    private static LiveWorkoutService.LiveRun run(Integer meters) {
        Instant stop = NOW.minusSeconds(300);
        return new LiveWorkoutService.LiveRun(UUID.randomUUID(), SportType.RUNNING, stop.minusSeconds(3000), stop, 3000,
                meters, 0, NOW, false);
    }

    /** Le sei serie del mock: riscaldamento, quattro da 1000 con 90 s di recupero, defaticamento. */
    private static List<LiveWorkoutService.StepMeasure> measured() {
        return List.of(new LiveWorkoutService.StepMeasure(708, 2003, null),
                new LiveWorkoutService.StepMeasure(276, 1001, 90),
                new LiveWorkoutService.StepMeasure(274, 998, 90),
                new LiveWorkoutService.StepMeasure(279, 1002, 94),
                new LiveWorkoutService.StepMeasure(271, 1000, null),
                new LiveWorkoutService.StepMeasure(730, 2010, null));
    }

    private TrainingPlan planOnFile() {
        TrainingPlan plan = UniformBlocks.fourByThousand(ATHLETE, SportType.RUNNING);
        when(plans.findByIdAndUserId(plan.getId(), ATHLETE)).thenReturn(Optional.of(plan));
        when(sessions.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
        return plan;
    }

    private WorkoutSession written() {
        ArgumentCaptor<WorkoutSession> captor = ArgumentCaptor.forClass(WorkoutSession.class);
        verify(sessions).saveAndFlush(captor.capture());
        return captor.getValue();
    }

    @Test
    @DisplayName("le serie del telefono finiscono sulle righe della scheda, con la spunta e il segno del telefono")
    void theSetsLandOnThePlansRows() {
        TrainingPlan plan = planOnFile();
        String print = RunSteps.of(plan).orElseThrow().print();

        LiveWorkoutService.Saved saved = live.saveIntervals(ATHLETE,
                new LiveWorkoutService.IntervalsRun(run(10_000), plan.getId(), print, measured()), NOW, Locale.ITALIAN);

        assertThat(saved.ok()).isTrue();
        WorkoutSession session = written();
        assertThat(session.getPlanId()).isEqualTo(plan.getId());
        assertThat(session.getPlanName()).isEqualTo("4 × 1.000 m");
        assertThat(session.isRecordedLive()).isTrue();
        assertThat(session.getSport()).as("lo sport della scheda").isEqualTo(SportType.RUNNING);
        assertThat(session.getBlocks()).hasSize(3);
        List<WorkoutBlockRep> reps = new ArrayList<>();
        session.getBlocks().forEach(block -> reps.addAll(block.getReps()));
        assertThat(reps).extracting(WorkoutBlockRep::getTimeS).containsExactly(708, 276, 274, 279, 271, 730);
        assertThat(reps).extracting(WorkoutBlockRep::getRecoveryS).containsExactly(null, 90, 90, 94, null, null);
        assertThat(reps).allMatch(WorkoutBlockRep::isCompleted).allMatch(WorkoutBlockRep::isFromPhone);
        verify(history).record(ATHLETE, session);
    }

    @Test
    @DisplayName("una scheda cambiata mentre si correva: i totali col suo nome, senza le serie")
    void aChangedPlanSavesTheTotals() {
        TrainingPlan plan = planOnFile();

        assertThat(live.saveIntervals(ATHLETE, new LiveWorkoutService.IntervalsRun(run(10_000), plan.getId(),
                "0000000000000000", measured()), NOW, Locale.ITALIAN).ok()).isTrue();

        WorkoutSession session = written();
        assertThat(session.getBlocks()).isEmpty();
        assertThat(session.getPlanName()).isEqualTo("4 × 1.000 m");
        assertThat(session.getDistanceM()).isEqualTo(10_000);
    }

    @Test
    @DisplayName("una scheda tolta, o di un altro atleta: la corsa si salva lo stesso, come corsa")
    void aPlanThatIsGoneSavesTheRun() {
        when(sessions.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
        UUID someoneElses = UUID.randomUUID();

        assertThat(live.saveIntervals(ATHLETE, new LiveWorkoutService.IntervalsRun(run(10_000), someoneElses,
                "0000000000000000", measured()), NOW, Locale.ITALIAN).ok()).isTrue();

        WorkoutSession session = written();
        assertThat(session.getPlanId()).isNull();
        assertThat(session.getBlocks()).isEmpty();
        assertThat(session.getPlanName()).isEqualTo("Corsa");
    }

    @Test
    @DisplayName("ogni serie nei limiti della sua colonna, e niente metri senza la distanza della corsa")
    void everySetIsWithinItsColumn() {
        LiveWorkoutService.LiveRun run = run(10_000);
        assertThat(LiveWorkoutService.checkSteps(run, measured())).isEmpty();
        assertThat(LiveWorkoutService.checkSteps(run, List.of(new LiveWorkoutService.StepMeasure(0, null, null))))
                .contains(LiveWorkoutService.Refusal.INVALID);
        assertThat(LiveWorkoutService.checkSteps(run, List.of(new LiveWorkoutService.StepMeasure(36_001, null, null))))
                .contains(LiveWorkoutService.Refusal.INVALID);
        assertThat(LiveWorkoutService.checkSteps(run, List.of(new LiveWorkoutService.StepMeasure(60, 0, null))))
                .contains(LiveWorkoutService.Refusal.INVALID);
        assertThat(LiveWorkoutService.checkSteps(run, List.of(new LiveWorkoutService.StepMeasure(60, null, 3_601))))
                .contains(LiveWorkoutService.Refusal.INVALID);
        assertThat(LiveWorkoutService.checkSteps(run, List.of(new LiveWorkoutService.StepMeasure(60, null, -1))))
                .contains(LiveWorkoutService.Refusal.INVALID);
        assertThat(LiveWorkoutService.checkSteps(run, List.of(new LiveWorkoutService.StepMeasure(null, 400, null))))
                .as("una serie non corsa non ha metri").contains(LiveWorkoutService.Refusal.INVALID);
        assertThat(LiveWorkoutService.checkSteps(run(null), List.of(new LiveWorkoutService.StepMeasure(60, 300, null))))
                .as("metri di una serie senza la distanza della corsa").contains(LiveWorkoutService.Refusal.INVALID);
        assertThat(LiveWorkoutService.checkSteps(run, List.of(new LiveWorkoutService.StepMeasure(null, null, null))))
                .isEmpty();
    }

    @Test
    @DisplayName("le serie non superano la corsa: i tempi col recupero e i metri, con due secondi e un metro per serie")
    void theSetsFitInsideTheRun() {
        LiveWorkoutService.LiveRun run = run(10_000);
        assertThat(LiveWorkoutService.checkSteps(run, List.of(new LiveWorkoutService.StepMeasure(2_900, null, 102))))
                .as("3002 secondi in 3000, con due secondi di arrotondamento").isEmpty();
        assertThat(LiveWorkoutService.checkSteps(run, List.of(new LiveWorkoutService.StepMeasure(2_900, null, 103))))
                .contains(LiveWorkoutService.Refusal.INVALID);
        assertThat(LiveWorkoutService.checkSteps(run, List.of(new LiveWorkoutService.StepMeasure(2_000, 10_001, null))))
                .isEmpty();
        assertThat(LiveWorkoutService.checkSteps(run, List.of(new LiveWorkoutService.StepMeasure(2_000, 10_002, null))))
                .contains(LiveWorkoutService.Refusal.INVALID);
    }

    @Test
    @DisplayName("una serie piu' veloce del record del mondo perde i suoi metri, e solo lei")
    void aSetFasterThanTheRecordLosesItsMetres() {
        TrainingPlan plan = planOnFile();
        List<LiveWorkoutService.StepMeasure> sprint = new ArrayList<>(measured());
        sprint.set(1, new LiveWorkoutService.StepMeasure(60, 1000, 90));

        assertThat(live.saveIntervals(ATHLETE, new LiveWorkoutService.IntervalsRun(run(10_000), plan.getId(),
                RunSteps.of(plan).orElseThrow().print(), sprint), NOW, Locale.ITALIAN).ok()).isTrue();

        List<WorkoutBlockRep> reps = new ArrayList<>();
        written().getBlocks().forEach(block -> reps.addAll(block.getReps()));
        assertThat(reps).extracting(WorkoutBlockRep::getDistanceM).containsExactly(2003, null, 998, 1002, 1000, 2010);
        assertThat(reps.get(1).getTimeS()).as("il tempo resta").isEqualTo(60);
        assertThat(LiveWorkoutService.credibleMeters(new LiveWorkoutService.StepMeasure(10, 105, null)))
                .as("10,5 m/s passano").isEqualTo(105);
        assertThat(LiveWorkoutService.credibleMeters(new LiveWorkoutService.StepMeasure(10, 106, null))).isNull();
    }

    @Test
    @DisplayName("solo corsa e trail, e al piu' duecento serie")
    void onlyRunningAndTrail() {
        LiveWorkoutService.LiveRun bike = new LiveWorkoutService.LiveRun(UUID.randomUUID(), SportType.CYCLING,
                NOW.minusSeconds(3300), NOW.minusSeconds(300), 3000, 20_000, 0, NOW, false);
        assertThat(live.saveIntervals(ATHLETE, new LiveWorkoutService.IntervalsRun(bike, UUID.randomUUID(),
                "0000000000000000", List.of()), NOW, Locale.ITALIAN).refusal()).isEqualTo(LiveWorkoutService.Refusal.INVALID);
        List<LiveWorkoutService.StepMeasure> many = new ArrayList<>();
        for (int i = 0; i <= RunSteps.MOST_STEPS; i++) {
            many.add(new LiveWorkoutService.StepMeasure(null, null, null));
        }
        assertThat(live.saveIntervals(ATHLETE, new LiveWorkoutService.IntervalsRun(run(10_000), UUID.randomUUID(),
                "0000000000000000", many), NOW, Locale.ITALIAN).refusal()).isEqualTo(LiveWorkoutService.Refusal.INVALID);
        verify(sessions, never()).saveAndFlush(any());
    }

    /**
     * I giri di un AMRAP (V273): la pagina li manda sulla finestra e sui blocchi del giro, e il server li scrive solo lì, dove
     * la scheda dice che c'è un AMRAP; un numero di giri su un'altra serie non si scrive.
     */
    @Test
    @DisplayName("i giri di un AMRAP finiscono sulla finestra e sul giro, e solo lì")
    void theRoundsOfAnAmrap() {
        TrainingPlan wod = new TrainingPlan(UUID.randomUUID(), ATHLETE, "AMRAP 12", SportType.CROSSFIT);
        app.myono.model.TrainingPlanBlock window = wod.addBlock(UUID.randomUUID(), app.myono.model.TrainingPlanBlock.Kind.WORK);
        window.update(app.myono.model.TrainingPlanBlock.Kind.WORK, app.myono.model.TrainingPlanBlock.Measure.TIME, null,
                List.of(new app.myono.model.TrainingPlanBlock.SetPlan(null, 720, null, null)), UUID::randomUUID);
        window.time(app.myono.model.TrainingPlanBlock.Timing.AMRAP);
        app.myono.model.TrainingPlanBlock squat = wod.addBlock(UUID.randomUUID(), app.myono.model.TrainingPlanBlock.Kind.WORK);
        squat.update(app.myono.model.TrainingPlanBlock.Kind.WORK, app.myono.model.TrainingPlanBlock.Measure.TIME, null,
                List.of(new app.myono.model.TrainingPlanBlock.SetPlan(null, null, null, null)), UUID::randomUUID);
        squat.name("Bodyweight_Squat");
        app.myono.model.TrainingPlanBlock cool = wod.addBlock(UUID.randomUUID(),
                app.myono.model.TrainingPlanBlock.Kind.COOLDOWN);
        cool.update(app.myono.model.TrainingPlanBlock.Kind.COOLDOWN, app.myono.model.TrainingPlanBlock.Measure.TIME, null,
                List.of(new app.myono.model.TrainingPlanBlock.SetPlan(null, 300, null, null)), UUID::randomUUID);
        when(plans.findByIdAndUserId(wod.getId(), ATHLETE)).thenReturn(Optional.of(wod));
        when(sessions.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
        String print = RunSteps.of(wod).orElseThrow().print();

        LiveWorkoutService.LiveRun run = new LiveWorkoutService.LiveRun(UUID.randomUUID(), SportType.CROSSFIT,
                NOW.minusSeconds(1500), NOW.minusSeconds(300), 1200, null, 0, NOW, false);
        assertThat(live.saveIntervals(ATHLETE, new LiveWorkoutService.IntervalsRun(run, wod.getId(), print, List.of(
                new LiveWorkoutService.StepMeasure(720, null, null, 7),
                new LiveWorkoutService.StepMeasure(null, null, null, 7),
                new LiveWorkoutService.StepMeasure(300, null, null, 4))), NOW, Locale.ITALIAN).ok()).isTrue();
        List<WorkoutBlockRep> reps = new ArrayList<>();
        written().getBlocks().forEach(block -> reps.addAll(block.getReps()));
        assertThat(reps).extracting(WorkoutBlockRep::getRounds).as("non sul defaticamento").containsExactly(7, 7, null);
        assertThat(reps.get(1).isCompleted()).as("il giro è fatto quanto i giri").isTrue();
        assertThat(LiveWorkoutService.checkSteps(run, List.of(new LiveWorkoutService.StepMeasure(720, null, null, 1000))))
                .as("mille giri non sono possibili").contains(LiveWorkoutService.Refusal.INVALID);
    }

    /** 16/12: a plan's running test, the test alone, sends its one set's time to the day's test once saved. */
    @Test
    @DisplayName("il test di corsa di un piano manda il tempo della sua serie al test del giorno; un'altra scheda no")
    void aRunTestSendsItsTime() {
        java.util.List<Object> sent = new java.util.ArrayList<>();
        live.setEvents(sent::add);
        TrainingPlan test = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Test", SportType.RUNNING);
        app.myono.dto.UniformBlocks.write(test.addBlock(UUID.randomUUID(), app.myono.model.TrainingPlanBlock.Kind.WORK),
                app.myono.model.TrainingPlanBlock.Kind.WORK, 1, 5000, null, null, null, null);
        test.writtenFrom("plan:run_test~alone:5");
        when(plans.findByIdAndUserId(test.getId(), ATHLETE)).thenReturn(Optional.of(test));
        when(sessions.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
        Instant stop = NOW.minusSeconds(300);
        LiveWorkoutService.LiveRun ran = new LiveWorkoutService.LiveRun(UUID.randomUUID(), SportType.RUNNING,
                stop.minusSeconds(1330), stop, 1325, 5004, 0, NOW, false);

        assertThat(live.saveIntervals(ATHLETE, new LiveWorkoutService.IntervalsRun(ran, test.getId(),
                RunSteps.of(test).orElseThrow().print(), List.of(new LiveWorkoutService.StepMeasure(1325, 5004, null))),
                NOW, Locale.ITALIAN).ok()).isTrue();
        assertThat(sent).singleElement().isEqualTo(new app.myono.event.RunTestRecorded(ATHLETE, ran.startedAt(), 1325, 5000));

        sent.clear();
        TrainingPlan plan = planOnFile();
        live.saveIntervals(ATHLETE, new LiveWorkoutService.IntervalsRun(run(10_000), plan.getId(),
                RunSteps.of(plan).orElseThrow().print(), measured()), NOW, Locale.ITALIAN);
        assertThat(sent).isEmpty();
    }
}
