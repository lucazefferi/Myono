package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import app.myono.dto.CatalogExercise;
import app.myono.model.SportType;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanExercise;
import app.myono.model.WorkoutExerciseLog;
import app.myono.model.WorkoutSession;
import app.myono.repository.TrainingPlanRepository;
import app.myono.repository.WorkoutSessionRepository;
import app.myono.util.IdGenerator;

/**
 * 29/12, Davide: «verifica che il peso venga calcolato per due negli esercizi ad arto singolo». With the box ticked it was. But
 * «Leg extension a una gamba» started with the box empty, and a workout written afterwards from its schedule lost the box, the
 * variant and the chosen group: both counted the kg of one side.
 */
class AnExerciseOnOneLimbCountsBothSidesTest {

    private static final ExerciseCatalog CATALOG = new ExerciseCatalog(app.myono.TestJson.mapper());
    private static final String ONE_LEG = "single-leg-extension";
    private static final String TWO_LEGS = "Leg_Extensions";

    private final UUID athlete = UUID.randomUUID();
    private final WorkoutSessionRepository sessions = mock(WorkoutSessionRepository.class);
    private final TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
    private final TrainingPlan plan = new TrainingPlan(UUID.randomUUID(), athlete, "Gambe");
    private WorkoutSessionService service;

    @BeforeEach
    void aSchedule() {
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(call -> UUID.randomUUID());
        TransactionTemplate transactions = mock(TransactionTemplate.class);
        when(transactions.execute(any())).thenAnswer(call -> ((TransactionCallback<?>) call.getArgument(0)).doInTransaction(null));
        service = new WorkoutSessionService(sessions, plans, ids, mock(GymCoachService.class), mock(InAppWorkoutHistory.class),
                TestClocks.utc(), transactions, new LoadProgression(), mock(SelfReportNotes.class),
                mock(DailyCheckInService.class), mock(HeavyLegs.class),
                mock(org.springframework.context.ApplicationEventPublisher.class), CatalogLinks.on(CATALOG),
                mock(GymPain.class), mock(GymCandidates.class));
        service.setCatalog(CATALOG);
        when(plans.lockByIdAndUserId(plan.getId(), athlete)).thenReturn(Optional.of(plan));
        when(plans.findByIdAndUserId(plan.getId(), athlete)).thenReturn(Optional.of(plan));
    }

    private TrainingPlanExercise planned(String catalogId, String name) {
        TrainingPlanExercise exercise = plan.addExercise(UUID.randomUUID(), name, null);
        if (catalogId != null) {
            exercise.linkToCatalog(catalogId, app.myono.model.CatalogLinkedBy.CHOICE);
        }
        exercise.addSet(UUID.randomUUID(), "10", new BigDecimal("30"), (short) 90);
        return exercise;
    }

    @Test
    @DisplayName("solo gli esercizi che nel nome dicono una gamba o un braccio, e che hanno la casella")
    void theNameSaysIt() {
        List<String> one = CATALOG.all().stream().filter(CatalogExercise::oneLimb).map(CatalogExercise::nameIt).toList();

        assertThat(one).contains("Leg extension a una gamba", "Pressa a una gamba", "Lat machine a un braccio",
                "Rematore con manubrio", "Hip thrust a una gamba");
        assertThat(one).as("qui le ripetizioni possono essere in tutto: lo dice l'atleta con la casella")
                .doesNotContain("Affondi con manubri", "Bulgarian split squat", "Alzate laterali ai cavi", "Plank laterale");
        assertThat(CATALOG.all()).filteredOn(CatalogExercise::oneLimb)
                .allSatisfy(exercise -> assertThat(exercise.limb()).isNotEqualTo(app.myono.model.Limb.NEUTRAL));
    }

    @Test
    @DisplayName("aggiunto in seduta dal catalogo parte con la casella accesa, e uno a due gambe no")
    void addedDuringTheWorkout() {
        WorkoutSession session = new WorkoutSession(UUID.randomUUID(), athlete, plan.getId(), "Gambe");
        when(sessions.findByIdAndUserId(session.getId(), athlete)).thenReturn(Optional.of(session));

        service.addFromCatalog(athlete, session.getId(), List.of(ONE_LEG, TWO_LEGS), null, "it");

        assertThat(session.getExercises()).extracting(WorkoutExerciseLog::getCatalogId).containsExactly(ONE_LEG, TWO_LEGS);
        assertThat(session.getExercises()).extracting(WorkoutExerciseLog::isSingleLimb).containsExactly(true, false);
    }

    @Test
    @DisplayName("un allenamento registrato dopo tiene casella, variante e gruppo della scheda, con le serie fatte da tutti e due i lati")
    void writtenAfterwardsItIsLikeTheSchedule() {
        planned(ONE_LEG, "Leg extension a una gamba");
        TrainingPlanExercise mine = planned(null, "Spinta strana");
        mine.singleLimb(true);
        mine.variant("con sbarra");
        mine.muscle("CHEST");
        planned(TWO_LEGS, "Leg extension");
        when(sessions.doneFromPlanSince(any(), any(), any())).thenReturn(Optional.empty());
        ArgumentCaptor<WorkoutSession> written = ArgumentCaptor.forClass(WorkoutSession.class);
        when(sessions.save(written.capture())).thenAnswer(call -> call.getArgument(0));
        org.springframework.test.util.ReflectionTestUtils.setField(plan, "sport", SportType.STRENGTH);

        Instant end = Instant.now();
        service.recordDone(athlete, plan.getId(), end.minusSeconds(3600), end);

        List<WorkoutExerciseLog> done = written.getValue().getExercises();
        assertThat(done).extracting(WorkoutExerciseLog::isSingleLimb).containsExactly(true, true, false);
        assertThat(done.get(1).getVariant()).isEqualTo("con sbarra");
        assertThat(done.get(1).getMuscle()).isEqualTo("CHEST");
        assertThat(done).flatExtracting(WorkoutExerciseLog::getSets)
                .allSatisfy(set -> assertThat(set.isCompleted() && set.isLeftDone() && set.isRightDone()).isTrue());
    }

    @Test
    @DisplayName("sostituito con uno a una gamba prende la casella, e rimettendo il suo la perde")
    void swappedAndPutBack() {
        TrainingPlanExercise legs = planned(TWO_LEGS, "Leg extension");
        WorkoutSession session = new WorkoutSession(UUID.randomUUID(), athlete, plan.getId(), "Gambe");
        WorkoutExerciseLog today = session.addExercise(UUID.randomUUID(), legs.getId(), "Leg extension");
        today.linkToCatalog(TWO_LEGS);
        today.addSet(UUID.randomUUID(), "10", new BigDecimal("30"), (short) 90);
        when(sessions.findByIdAndUserId(session.getId(), athlete)).thenReturn(Optional.of(session));

        service.swapTodayToName(athlete, session.getId(), today.getId(), "Leg extension a una gamba", ONE_LEG, null);
        assertThat(today.getCatalogId()).isEqualTo(ONE_LEG);
        assertThat(today.isSingleLimb()).isTrue();

        service.swapToday(athlete, session.getId(), today.getId(), null, "it", null);
        assertThat(today.getCatalogId()).isEqualTo(TWO_LEGS);
        assertThat(today.isSingleLimb()).isFalse();
    }

    @Test
    @DisplayName("e la sagoma di una scheda salvata conta già i due lati")
    void theSilhouetteOfASchedule() {
        var line = new app.myono.dto.PlanExerciseView(UUID.randomUUID(), "Leg extension a una gamba", null,
                List.of(new app.myono.dto.PlanSetView(UUID.randomUUID(), (short) 1, "10", new BigDecimal("30"), (short) 90)),
                ONE_LEG, null, false);

        assertThat(MuscleWork.ofPlan(List.of(line), exercise -> CATALOG.find(exercise.catalogId()), false).orElseThrow().totalKg())
                .isEqualTo(600);
    }
}
