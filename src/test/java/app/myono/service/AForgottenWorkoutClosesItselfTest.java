package app.myono.service;

import static app.myono.service.CatalogLinks.NO_CATALOG;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import app.myono.dto.ForgottenWorkout;
import app.myono.model.WorkoutExerciseLog;
import app.myono.model.WorkoutSession;
import app.myono.model.WorkoutSetLog;
import app.myono.repository.TrainingPlanRepository;
import app.myono.repository.WorkoutSessionRepository;
import app.myono.util.IdGenerator;

/**
 * Una seduta dimenticata aperta si chiude da sola, e una scritta dopo prende la durata dell'atleta.
 *
 * <p>S-080, regole di Davide del 25/09. Il difetto: una seduta rimasta aperta 14 ore scriveva
 * «Calorie totali 1475», e una registrata a posteriori in tre minuti valeva 78 kcal invece di circa
 * 236. Le regole: dopo due ore senza nessuna serie spuntata si chiude, e la durata va fino all'ultima
 * serie spuntata; senza nessuna serie spuntata si cancella; per una seduta scritta dopo l'atleta
 * scrive la durata, e la stima parte da quella.
 */
class AForgottenWorkoutClosesItselfTest {

    private final UUID athlete = UUID.randomUUID();
    private final UUID sessionId = UUID.randomUUID();

    private WorkoutSessionRepository sessions;
    private GymCoachService coach;
    private SelfReportNotes selfReports;
    private InAppWorkoutHistory history;
    private WorkoutSessionService service;
    private WorkoutSession session;

    @BeforeEach
    void setUp() {
        sessions = mock(WorkoutSessionRepository.class);
        coach = mock(GymCoachService.class);
        selfReports = mock(SelfReportNotes.class);
        history = mock(InAppWorkoutHistory.class);
        service = new WorkoutSessionService(sessions, mock(TrainingPlanRepository.class),
                mock(IdGenerator.class), coach, history, mock(AthleteClock.class),
                new TransactionTemplate(mock(PlatformTransactionManager.class)),
                new LoadProgression(), selfReports, mock(DailyCheckInService.class),
                mock(HeavyLegs.class), mock(org.springframework.context.ApplicationEventPublisher.class), NO_CATALOG, org.mockito.Mockito.mock(GymPain.class), mock(app.myono.service.GymCandidates.class));
        session = new WorkoutSession(sessionId, athlete, null, "Gambe");
        when(sessions.findByIdAndUserId(sessionId, athlete)).thenReturn(Optional.of(session));
    }

    private WorkoutSetLog aSet() {
        WorkoutExerciseLog squat = session.addExercise(UUID.randomUUID(), null, "Squat");
        return squat.addSet(UUID.randomUUID(), "8", null, (short) 90);
    }

    private void closeAt(Instant now) {
        service.closeForgotten(new ForgottenWorkout(sessionId, athlete), now);
    }

    @Test
    @DisplayName("ticking a set writes when, and unticking forgets it")
    void aTickKnowsWhen() {
        WorkoutSetLog set = aSet();

        set.toggle();
        assertThat(set.getCompletedAt()).isNotNull();
        set.toggle();
        assertThat(set.getCompletedAt()).isNull();
    }

    @Test
    @DisplayName("two hours after the last ticked set it closes there, without asking the model")
    void itClosesAtTheLastTickedSet() {
        WorkoutSetLog set = aSet();
        set.toggle();

        closeAt(set.getCompletedAt().plus(Duration.ofHours(3)));

        assertThat(session.isFinished()).isTrue();
        assertThat(session.getFinishedAt()).isEqualTo(set.getCompletedAt());
        verify(history).record(athlete, session);
        verifyNoInteractions(coach, selfReports);
    }

    @Test
    @DisplayName("within two hours of the last set it stays open")
    void itWaitsTwoHours() {
        WorkoutSetLog set = aSet();
        set.toggle();

        closeAt(set.getCompletedAt().plus(Duration.ofMinutes(119)));

        assertThat(session.isFinished()).isFalse();
    }

    @Test
    @DisplayName("with no set ticked it is deleted, and nothing reaches the history")
    void withNothingTickedItIsDeleted() {
        aSet();

        closeAt(session.getStartedAt().plus(Duration.ofHours(3)));

        verify(sessions).delete(session);
        verify(history, never()).record(any(), any());
    }

    @Test
    @DisplayName("a duration the athlete wrote is the one it closes with")
    void aStatedDurationWins() {
        WorkoutSetLog set = aSet();
        set.toggle();
        assertThat(service.stateDuration(athlete, sessionId, 60)).isTrue();

        closeAt(set.getCompletedAt().plus(Duration.ofHours(3)));

        assertThat(Duration.between(session.getStartedAt(), session.getFinishedAt()))
                .isEqualTo(Duration.ofMinutes(60));
    }

    /**
     * Scritta subito dopo averla fatta, senza cambiare l'ora: aperta tre minuti fa, un'ora
     * dichiarata. Finisce adesso e dura un'ora, non finisce fra cinquantasette minuti.
     */
    @Test
    @DisplayName("finished right after writing it up, it ends now and lasts what the athlete said")
    void writtenUpAfterwardsItEndsNow() {
        Instant now = session.getStartedAt().plus(Duration.ofMinutes(3));
        session.setStatedMinutes(60);

        session.finishAt(now, now);

        assertThat(session.getFinishedAt()).isEqualTo(now);
        assertThat(Duration.between(session.getStartedAt(), session.getFinishedAt()))
                .isEqualTo(Duration.ofMinutes(60));
    }

    @Test
    @DisplayName("a duration outside 1 to 600 minutes is refused, and a finished session keeps its own")
    void theDurationIsChecked() {
        assertThat(service.stateDuration(athlete, sessionId, 0)).isFalse();
        assertThat(service.stateDuration(athlete, sessionId, 601)).isFalse();
        assertThat(service.stateDuration(athlete, sessionId, null)).isTrue();

        session.finish();
        assertThat(service.stateDuration(athlete, sessionId, 45)).isFalse();
    }
}
