package app.hybrx.service;

import static app.hybrx.service.CatalogLinks.NO_CATALOG;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import app.hybrx.dto.GymCoachReply;
import app.hybrx.model.WorkoutSession;
import app.hybrx.repository.TrainingPlanRepository;
import app.hybrx.repository.WorkoutSessionRepository;
import app.hybrx.util.IdGenerator;

/**
 * <b>«Termina allenamento» non aspetta il coach.</b>
 *
 * <p>Luca, 21/10, con la cattura di «Un attimo…» sotto il bottone: <i>«se premo termina allenamento, deve passare
 * immediatamente a una schermata di riepilogo»</i>. La chiusura chiedeva il riepilogo al modello prima di rispondere;
 * ora chiude e basta, e il riepilogo lo chiede la pagina ({@code summarise}), una volta.
 */
class TheFinishDoesNotWaitForTheCoachTest {

    private final UUID athlete = UUID.randomUUID();
    private final UUID sessionId = UUID.randomUUID();
    private WorkoutSession session;
    private GymCoachService coach;
    private WorkoutSessionService service;

    @BeforeEach
    void setUp() {
        session = new WorkoutSession(sessionId, athlete, null, "Gambe A");
        WorkoutSessionRepository sessions = mock(WorkoutSessionRepository.class);
        when(sessions.findByIdAndUserId(sessionId, athlete)).thenReturn(Optional.of(session));
        when(sessions.findByUserIdAndPlanIdAndFinishedAtIsNotNullOrderByStartedAtDesc(any(), any(), any()))
                .thenReturn(List.of());
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(call -> UUID.randomUUID());
        TransactionTemplate transactions = mock(TransactionTemplate.class);
        when(transactions.execute(any())).thenAnswer(call ->
                ((TransactionCallback<?>) call.getArgument(0)).doInTransaction(null));
        org.mockito.Mockito.doAnswer(call -> {
            ((java.util.function.Consumer<org.springframework.transaction.TransactionStatus>) call.getArgument(0))
                    .accept(null);
            return null;
        }).when(transactions).executeWithoutResult(any());
        coach = mock(GymCoachService.class);
        when(coach.sessionContext(any(WorkoutSession.class))).thenReturn("context");
        when(coach.sessionSummary(any(UUID.class), any(String.class)))
                .thenReturn(GymCoachReply.answered("<p>Seduta solida.</p>"));
        service = new WorkoutSessionService(sessions, mock(TrainingPlanRepository.class), ids, coach,
                mock(InAppWorkoutHistory.class), TestClocks.utc(), transactions, new LoadProgression(),
                mock(SelfReportNotes.class), mock(DailyCheckInService.class), mock(HeavyLegs.class),
                mock(org.springframework.context.ApplicationEventPublisher.class), NO_CATALOG, mock(GymPain.class),
                mock(GymCandidates.class));
    }

    @Test
    @DisplayName("«Termina» chiude la seduta senza chiamare il modello")
    void theFinishCallsNoModel() {
        assertThat(service.finish(athlete, sessionId)).isTrue();

        assertThat(session.isFinished()).isTrue();
        verify(coach, never()).sessionSummary(any(), any());
        assertThat(service.finish(UUID.randomUUID(), sessionId)).as("la seduta di un altro").isFalse();
    }

    @Test
    @DisplayName("il riepilogo si chiede dopo, si scrive sulla seduta, e la seconda volta non costa niente")
    void theSummaryIsAskedOnce() {
        assertThat(service.summarise(athlete, sessionId)).as("aperta: niente da riassumere").isEmpty();
        service.finish(athlete, sessionId);

        assertThat(service.summarise(athlete, sessionId)).get().extracting(GymCoachReply::isAnswered).isEqualTo(true);
        assertThat(session.getAiSummary()).contains("Seduta solida.");
        service.summarise(athlete, sessionId);
        verify(coach, times(1)).sessionSummary(any(), any());
    }
}
