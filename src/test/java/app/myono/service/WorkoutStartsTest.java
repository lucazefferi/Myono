package app.myono.service;

import static app.myono.service.CatalogLinks.NO_CATALOG;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;

import app.myono.dto.WorkoutStart;
import app.myono.model.SportType;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanBlock;
import app.myono.model.WorkoutSession;
import app.myono.repository.TrainingPlanRepository;
import app.myono.repository.WorkoutSessionRepository;
import app.myono.util.IdGenerator;

/**
 * Un giro Esegui → Termina si ferma: al più {@link WorkoutStarts#MOST_PER_DAY} sedute e
 * {@link WorkoutStarts#MOST_ROWS_PER_DAY} righe copiate in 24 ore, contate dal database (14/11).
 *
 * <p>«Una seduta aperta alla volta» non lo fermava: «Termina» libera il posto, e ogni avvio di una scheda a blocchi
 * copia fino a mille righe. Il commento in {@code WorkoutSessionService} diceva il contrario. La query vera la prova
 * {@code WorkoutStartsIT}.
 */
class WorkoutStartsTest {

    private final UUID athlete = UUID.randomUUID();
    private final UUID planId = UUID.randomUUID();
    private WorkoutSessionRepository sessions;
    private DiskSpace disk;
    private WorkoutSessionService service;
    private TrainingPlanRepository plans;

    @BeforeEach
    void setUp() {
        sessions = mock(WorkoutSessionRepository.class);
        plans = mock(TrainingPlanRepository.class);
        disk = mock(DiskSpace.class);
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(call -> UUID.randomUUID());
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.zoneOf(any(UUID.class))).thenReturn(java.time.ZoneId.of("Europe/Rome"));
        service = new WorkoutSessionService(
                sessions, plans, ids, mock(GymCoachService.class), mock(InAppWorkoutHistory.class), clock,
                mock(TransactionTemplate.class), new LoadProgression(),
                mock(SelfReportNotes.class), mock(DailyCheckInService.class), mock(HeavyLegs.class),
                mock(org.springframework.context.ApplicationEventPublisher.class), NO_CATALOG, mock(GymPain.class),
                mock(GymCandidates.class));
        service.setStarts(new WorkoutStarts(sessions, disk));
        // Una scheda di palestra: un esercizio e tre serie, quattro righe copiate.
        TrainingPlan plan = new TrainingPlan(planId, athlete, "Push Day");
        var exercise = plan.addExercise(UUID.randomUUID(), "Panca piana", null);
        for (int i = 0; i < 3; i++) {
            exercise.addSet(UUID.randomUUID(), "8", null, (short) 90);
        }
        when(plans.findByIdAndUserId(planId, athlete)).thenReturn(Optional.of(plan));
    }

    private void today(long started, long rows) {
        when(sessions.startedSince(eq(athlete), any(Instant.class)))
                .thenReturn(List.<Object[]>of(new Object[] {started, rows}));
    }

    @Test
    @DisplayName("sotto i due tetti la seduta parte come sempre")
    void underBothCeilingsItStarts() {
        today(WorkoutStarts.MOST_PER_DAY - 1, WorkoutStarts.MOST_ROWS_PER_DAY - 4);

        WorkoutStart start = service.start(athlete, planId);

        assertThat(start.started()).isTrue();
        verify(sessions).save(any(WorkoutSession.class));
    }

    @Test
    @DisplayName("la ventunesima seduta del giorno non parte, non si salva, e dice perché")
    void theTwentyFirstDoesNotStart() {
        today(WorkoutStarts.MOST_PER_DAY, 0);

        WorkoutStart start = service.start(athlete, planId);

        assertThat(start.started()).isFalse();
        assertThat(start.refusalKey()).isEqualTo(WorkoutStarts.TOO_MANY);
        verify(sessions, never()).save(any());
    }

    @Test
    @DisplayName("le righe si contano con quelle che la seduta porta: tre oltre il tetto, e non parte")
    void theRowsCountWithTheOnesItBrings() {
        today(1, WorkoutStarts.MOST_ROWS_PER_DAY - 3);

        assertThat(service.start(athlete, planId).refusalKey()).isEqualTo(WorkoutStarts.TOO_MANY);
        verify(sessions, never()).save(any());
    }

    @Test
    @DisplayName("con il disco quasi pieno non parte, con la frase del disco, e il database non si conta")
    void aFullDiskStopsIt() {
        when(disk.almostFull()).thenReturn(true);

        assertThat(service.start(athlete, planId).refusalKey()).isEqualTo(DiskSpace.FULL);
        verify(sessions, never()).save(any());
        verify(sessions, never()).startedSince(any(), any());
    }

    @Test
    @DisplayName("un doppio tocco fermato da «una alla volta» non conta: il tetto non si guarda nemmeno")
    void aDoubleTapIsNotCounted() {
        WorkoutSession open = new WorkoutSession(UUID.randomUUID(), athlete, planId, "Push Day");
        when(sessions.findByUserIdAndFinishedAtIsNullOrderByStartedAtDesc(eq(athlete), any()))
                .thenReturn(List.of(open));

        assertThat(service.start(athlete, planId).wasBlocked()).isTrue();
        verify(sessions, never()).startedSince(any(), any());
    }

    @Test
    @DisplayName("una seduta a blocchi conta i suoi blocchi e le sue ripetute")
    void aBlockSessionCountsItsReps() {
        TrainingPlan blocks = new TrainingPlan(UUID.randomUUID(), athlete, "Ripetute", SportType.RUNNING);
        TrainingPlanBlock block = blocks.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WORK);
        while (block.getSets().size() < 10) {
            block.addSet(UUID::randomUUID);
        }
        WorkoutSession session = new WorkoutSession(UUID.randomUUID(), athlete, blocks.getId(), "Ripetute",
                SportType.RUNNING);
        session.copyBlocksFrom(blocks, UUID::randomUUID);

        assertThat(session.rowsCopied()).as("un blocco e le sue dieci serie").isEqualTo(11);
    }
}
