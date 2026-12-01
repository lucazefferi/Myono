package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import app.myono.model.CatalogLinkedBy;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanExercise;
import app.myono.model.WorkoutExerciseLog;
import app.myono.model.WorkoutSession;
import app.myono.model.WorkoutSetLog;
import app.myono.repository.TrainingPlanRepository;
import app.myono.repository.WorkoutSessionRepository;
import app.myono.service.LoadProgression.Kit;
import app.myono.util.IdGenerator;

/**
 * <b>Nella settimana di scarico la scheda in esecuzione propone i carichi più leggeri</b> (Luca, 03/11: <i>«Nella
 * settimana di scarico con le tue schede: la scheda in esecuzione deve mettere da sola i carichi al 70%»</i>; e il 01/12,
 * dopo che Davide si era trovato tutti i carichi a due terzi senza averlo chiesto: <i>«Scarico deve essere una proposta»</i>).
 * «Esegui» parte con i carichi della scheda; «Abbassa» li porta giù, «Lascia così» li lascia.
 *
 * <p>Il 70% arrotondato per difetto alla griglia dell'attrezzo ({@link LoadProgression#lighter}): i manubri da 12 sono
 * 8, non 8,4; il bilanciere da 62,5 è 42,5. Quella settimana nessuna voce sale, la scheda non si riscrive con i carichi
 * leggeri, e la progressione non impara da lei. Una settimana normale, e una seduta che non è di un piano, restano come
 * erano. Prima del 03/11 lo diceva solo la nota della seduta, e il tracker proponeva i carichi di sempre.
 */
class ADeloadWeekStartsLighterTest {

    private static final ExerciseCatalog CATALOG = new ExerciseCatalog(app.myono.TestJson.mapper());
    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";
    private static final String LAT = "Wide-Grip_Lat_Pulldown";
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 3);

    private final UUID athlete = UUID.randomUUID();
    private final HeavyLegs heavyLegs = mock(HeavyLegs.class);
    private WorkoutSessionRepository sessions;
    private WorkoutSessionService service;
    private TrainingPlan plan;
    private TrainingPlanExercise curl;
    private TrainingPlanExercise bench;

    @BeforeEach
    void setUp() {
        sessions = mock(WorkoutSessionRepository.class);
        TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(call -> UUID.randomUUID());
        TransactionTemplate transactions = mock(TransactionTemplate.class);
        when(transactions.execute(any())).thenAnswer(call ->
                ((TransactionCallback<?>) call.getArgument(0)).doInTransaction(null));
        GymCoachService coach = mock(GymCoachService.class);
        when(coach.sessionContext(any(WorkoutSession.class))).thenReturn("context");
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(any(UUID.class))).thenReturn(TODAY);
        when(clock.zoneOf(any(UUID.class))).thenReturn(java.time.ZoneOffset.UTC);
        DailyCheckInService checkIns = mock(DailyCheckInService.class);
        when(checkIns.recent(any())).thenReturn(Optional.empty());
        service = new WorkoutSessionService(sessions, plans, ids, coach, mock(InAppWorkoutHistory.class), clock,
                transactions, new LoadProgression(), mock(SelfReportNotes.class), checkIns, heavyLegs,
                mock(org.springframework.context.ApplicationEventPublisher.class), CatalogLinks.on(CATALOG),
                mock(GymPain.class), mock(GymCandidates.class));

        plan = new TrainingPlan(UUID.randomUUID(), athlete, "Spinta");
        curl = plan.addExercise(UUID.randomUUID(), "Curl con manubri", null);
        curl.addSet(UUID.randomUUID(), "10", new BigDecimal("12"), (short) 90);
        curl.addSet(UUID.randomUUID(), "10", new BigDecimal("12"), (short) 90);
        // Il coach aveva lasciato pronto un aumento: nella settimana di scarico non si propone.
        curl.setCoachRaiseStep(new BigDecimal("2"));
        bench = plan.addExercise(UUID.randomUUID(), "Panca piana con bilanciere", null);
        bench.linkToCatalog(BENCH, CatalogLinkedBy.CHOICE);
        bench.addSet(UUID.randomUUID(), "5", new BigDecimal("62.5"), (short) 180);
        when(plans.findByIdAndUserId(plan.getId(), athlete)).thenReturn(Optional.of(plan));
    }

    @Test
    @DisplayName("i carichi al 70% per difetto sulla griglia: manubri 12 → 8, bilanciere 62,5 → 42,5, una macchina dal suo passo")
    void theLoadsGoDownOnTheirGrid() {
        assertThat(LoadProgression.lighter(new BigDecimal("12"), Kit.DUMBBELL, List.of())).isEqualByComparingTo("8");
        assertThat(LoadProgression.lighter(new BigDecimal("62.5"), Kit.BARBELL, List.of())).isEqualByComparingTo("42.5");
        // Una pila da cinque, imparata dai suoi carichi: 50 × 0,7 = 35, sulla griglia.
        assertThat(LoadProgression.lighter(new BigDecimal("55"), Kit.MACHINE,
                List.of(new BigDecimal("45"), new BigDecimal("50")))).isEqualByComparingTo("35");
        // Senza storia e con un carico che non è un multiplo di cinque, la pila ha il passo da 2,5: 47 × 0,7 = 32,9.
        assertThat(LoadProgression.lighter(new BigDecimal("47"), Kit.MACHINE, List.of())).isEqualByComparingTo("32.5");
        // Il kettlebell da 16 sale di quattro: 11,2 è il kettlebell da 8.
        assertThat(LoadProgression.lighter(new BigDecimal("16"), Kit.KETTLEBELL, List.of())).isEqualByComparingTo("8");
        // Mai sotto il manubrio più piccolo, e il corpo libero resta corpo libero.
        assertThat(LoadProgression.lighter(new BigDecimal("2"), Kit.DUMBBELL, List.of())).isEqualByComparingTo("2");
        assertThat(LoadProgression.lighter(null, Kit.OTHER, List.of())).isNull();
    }

    @Test
    @DisplayName("scarico oggi: «Esegui» parte con i carichi della scheda e senza aumento; «Abbassa» li porta giù, la scheda resta")
    void aDeloadSessionStartsLighter() {
        when(sessions.lighterToday(athlete, plan.getId(), TODAY)).thenReturn(true);

        WorkoutSession started = started();

        assertThat(started.isLighter()).as("niente di deciso per l'atleta").isFalse();
        assertThat(loads(started, curl)).as("i carichi della scheda, senza l'aumento").containsExactly("12", "12");
        assertThat(loads(started, bench)).containsExactly("62.5");
        assertThat(line(started, curl).isRaisePending()).as("nella settimana di scarico non si sale").isFalse();

        when(sessions.findByIdAndUserId(started.getId(), athlete)).thenReturn(Optional.of(started));
        service.decideDeload(athlete, started.getId(), true);

        assertThat(started.isLighter()).isTrue();
        assertThat(loads(started, curl)).as("manubri da 12 al 70%, per difetto sulla griglia da due")
                .containsExactly("8", "8");
        assertThat(loads(started, bench)).as("bilanciere da 62,5 al 70%, sulla griglia da 2,5").containsExactly("42.5");
        assertThat(curl.getSets().get(0).getWeightKg()).as("la scheda non cambia").isEqualByComparingTo("12");
    }

    @Test
    @DisplayName("«Lascia così»: i carichi restano; una serie già fatta o un carico scritto non scendono con «Abbassa»")
    void keepingOrTouchedSetsStayAsTheyAre() {
        when(sessions.lighterToday(athlete, plan.getId(), TODAY)).thenReturn(true);
        WorkoutSession started = started();
        when(sessions.findByIdAndUserId(started.getId(), athlete)).thenReturn(Optional.of(started));

        service.decideDeload(athlete, started.getId(), false);
        assertThat(started.isLighter()).isFalse();
        assertThat(loads(started, curl)).containsExactly("12", "12");

        WorkoutSession other = started;
        line(other, curl).getSets().get(0).toggle();
        service.decideDeload(athlete, other.getId(), true);
        assertThat(loads(other, curl)).as("la prima fatta resta, la seconda scende").containsExactly("12", "8");

        when(sessions.lighterToday(athlete, plan.getId(), TODAY)).thenReturn(false);
        WorkoutSession normal = new WorkoutSession(UUID.randomUUID(), athlete, plan.getId(), plan.getName());
        when(sessions.findByIdAndUserId(normal.getId(), athlete)).thenReturn(Optional.of(normal));
        service.decideDeload(athlete, normal.getId(), true);
        assertThat(normal.isLighter()).as("un giorno che non è di scarico: un modulo vecchio non alleggerisce").isFalse();
    }

    @Test
    @DisplayName("una settimana normale, o una scheda senza seduta di scarico oggi: i carichi della scheda e l'aumento")
    void aNormalWeekIsUnchanged() {
        WorkoutSession started = started();

        assertThat(started.isLighter()).isFalse();
        assertThat(loads(started, curl)).as("12 più l'aumento lasciato pronto").containsExactly("14", "14");
        assertThat(loads(started, bench)).containsExactly("62.5");
        assertThat(line(started, curl).isRaisePending()).isTrue();
    }

    /**
     * Davide, 20/11, con la cattura di uno split squat bulgaro: <i>«prima consiglia di abbassare, poi di aumentare il carico?»</i>.
     * Un esercizio che il coach propone di alleggerire per una corsa dura non parte con un aumento, come uno sotto un dolore.
     */
    @Test
    @DisplayName("un esercizio di gambe pesanti prima di una corsa dura non ha l'aumento del coach")
    void aHeavyLegExerciseIsNotRaised() {
        when(heavyLegs.forSession(athlete, plan.getId(), TODAY)).thenReturn(Optional.of(new HeavyLegs.Warning(plan.getId(),
                "Spinta", app.myono.model.SessionKind.LONG_RUN, false,
                List.of(new HeavyLegs.Exercise(curl.getId(), "Curl con manubri", "Curl seduto")))));

        WorkoutSession started = started();

        assertThat(loads(started, curl)).as("niente +2: resta il carico della scheda").containsExactly("12", "12");
        assertThat(line(started, curl).isRaisePending()).isFalse();
    }

    @Test
    @DisplayName("finita, una seduta di scarico non riscrive i carichi della scheda e non decide l'aumento")
    void aDeloadSessionLeavesThePlanAlone() {
        when(sessions.lighterToday(athlete, plan.getId(), TODAY)).thenReturn(true);
        WorkoutSession started = started();
        when(sessions.findByIdAndUserId(started.getId(), athlete)).thenReturn(Optional.of(started));
        service.decideDeload(athlete, started.getId(), true);
        line(started, curl).getSets().forEach(WorkoutSetLog::toggle);
        line(started, bench).getSets().forEach(WorkoutSetLog::toggle);
        when(sessions.findByIdAndUserId(started.getId(), athlete)).thenReturn(Optional.of(started));

        service.finish(athlete, started.getId());

        assertThat(curl.getSets()).extracting(set -> set.getWeightKg().stripTrailingZeros().toPlainString())
                .as("la settimana dopo la scheda torna con i suoi carichi").containsExactly("12", "12");
        assertThat(bench.getSets().get(0).getWeightKg()).isEqualByComparingTo("62.5");
        assertThat(curl.getCoachRaiseStepKg()).as("il verdetto di prima resta per la settimana dopo")
                .isEqualByComparingTo("2");
    }

    @Test
    @DisplayName("la storia della progressione lascia fuori le sedute di scarico: una settimana leggera non la ferma")
    void theProgressionDoesNotLearnFromADeload() {
        TrainingPlan only = new TrainingPlan(UUID.randomUUID(), athlete, "Tirata");
        TrainingPlanExercise lat = only.addExercise(UUID.randomUUID(), "Lat machine", null);
        lat.linkToCatalog(LAT, CatalogLinkedBy.CHOICE);
        lat.addSet(UUID.randomUUID(), "10", new BigDecimal("50"), (short) 90);
        // Dalla più recente: oggi 50, la settimana di scarico a 35, prima due volte 50. Tutte chiuse. Letto il 35, oggi
        // sarebbe la prima seduta al carico di adesso e non si salirebbe; senza, sono tre di fila a 50.
        WorkoutSession today = done(only, lat, "50", false);
        when(sessions.findByIdAndUserId(today.getId(), athlete)).thenReturn(Optional.of(today));
        when(sessions.finishedWithExercises(eq(athlete), any(), any(), any())).thenReturn(List.of(today,
                done(only, lat, "35", true), done(only, lat, "50", false), done(only, lat, "50", false)));
        service = serviceWith(only);

        service.finish(athlete, today.getId());

        assertThat(lat.getCoachRaiseStepKg()).as("tre sedute chiuse a 50 sulla pila da cinque: si sale di 5")
                .isEqualByComparingTo("5");
    }

    private WorkoutSessionService serviceWith(TrainingPlan only) {
        TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
        when(plans.findByIdAndUserId(only.getId(), athlete)).thenReturn(Optional.of(only));
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(call -> UUID.randomUUID());
        TransactionTemplate transactions = mock(TransactionTemplate.class);
        when(transactions.execute(any())).thenAnswer(call ->
                ((TransactionCallback<?>) call.getArgument(0)).doInTransaction(null));
        GymCoachService coach = mock(GymCoachService.class);
        when(coach.sessionContext(any(WorkoutSession.class))).thenReturn("context");
        DailyCheckInService checkIns = mock(DailyCheckInService.class);
        when(checkIns.recent(any())).thenReturn(Optional.empty());
        return new WorkoutSessionService(sessions, plans, ids, coach, mock(InAppWorkoutHistory.class),
                TestClocks.utc(), transactions, new LoadProgression(), mock(SelfReportNotes.class), checkIns,
                mock(HeavyLegs.class), mock(org.springframework.context.ApplicationEventPublisher.class),
                CatalogLinks.on(CATALOG), mock(GymPain.class), mock(GymCandidates.class));
    }

    /** Una seduta finita della scheda con una serie da 10 spuntata a questo carico; di scarico se {@code lighter}. */
    private WorkoutSession done(TrainingPlan of, TrainingPlanExercise line, String kg, boolean lighter) {
        WorkoutSession session = new WorkoutSession(UUID.randomUUID(), athlete, of.getId(), of.getName());
        if (lighter) {
            session.startLighter();
        }
        WorkoutExerciseLog exercise = session.addExercise(UUID.randomUUID(), line.getId(), line.getName());
        exercise.linkToCatalog(LAT);
        exercise.addSet(UUID.randomUUID(), "10", new BigDecimal(kg), (short) 90).toggle();
        return session;
    }

    private WorkoutSession started() {
        assertThat(service.start(athlete, plan.getId()).started()).isTrue();
        ArgumentCaptor<WorkoutSession> saved = ArgumentCaptor.forClass(WorkoutSession.class);
        verify(sessions).save(saved.capture());
        return saved.getValue();
    }

    private static WorkoutExerciseLog line(WorkoutSession session, TrainingPlanExercise of) {
        return session.getExercises().stream().filter(e -> of.getId().equals(e.getPlanExerciseId())).findFirst()
                .orElseThrow();
    }

    private static List<String> loads(WorkoutSession session, TrainingPlanExercise of) {
        return line(session, of).getSets().stream()
                .map(set -> set.getWeightKg().stripTrailingZeros().toPlainString()).toList();
    }
}
