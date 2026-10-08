package app.hybrx.service;

import static app.hybrx.service.CatalogLinks.NO_CATALOG;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import app.hybrx.model.WorkoutSession;
import app.hybrx.repository.TrainingPlanRepository;
import app.hybrx.repository.WorkoutSessionRepository;
import app.hybrx.util.IdGenerator;

/**
 * «Termina allenamento» chiude la seduta e lascia stare la sua nota.
 *
 * <p>La nota della seduta si salva da sola, con il suo modulo, uscendo dal campo; «Termina» è un
 * modulo accanto, che non la porta. Il server la leggeva lo stesso e la riscriveva vuota: ogni seduta
 * finita perdeva la sua nota, e con lei la sola cosa che la chiusura esiste per leggere - «il
 * ginocchio ha cominciato a far male alla terza serie» doveva diventare una nota del coach, e non
 * arrivava nemmeno alla lettura (scan S-146). Visto sull'applicazione vera: la nota salvata, poi
 * «Termina», poi {@code notes} a null.
 */
class FinishingKeepsTheSessionNoteTest {

    private static final String NOTE = "il ginocchio ha cominciato a far male alla terza serie";

    @Test
    @DisplayName("la nota scritta durante la seduta c'è ancora dopo «Termina», e arriva alla lettura")
    void theNoteSurvivesTheFinish() {
        UUID athlete = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        WorkoutSession session = new WorkoutSession(sessionId, athlete, null, "Gambe A");
        session.updateNotes(NOTE);

        WorkoutSessionRepository sessions = mock(WorkoutSessionRepository.class);
        when(sessions.findByIdAndUserId(sessionId, athlete)).thenReturn(Optional.of(session));
        when(sessions.findByUserIdAndPlanIdAndFinishedAtIsNotNullOrderByStartedAtDesc(any(), any(), any()))
                .thenReturn(List.of());
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(call -> UUID.randomUUID());
        TransactionTemplate transactions = mock(TransactionTemplate.class);
        when(transactions.execute(any())).thenAnswer(call ->
                ((TransactionCallback<?>) call.getArgument(0)).doInTransaction(null));
        GymCoachService coach = mock(GymCoachService.class);
        when(coach.sessionContext(any(WorkoutSession.class))).thenReturn("context");
        when(coach.sessionSummary(any(UUID.class), any(String.class)))
                .thenReturn(app.hybrx.dto.GymCoachReply.unavailable("gym.coach.unavailable"));
        SelfReportNotes selfReports = mock(SelfReportNotes.class);

        new WorkoutSessionService(sessions, mock(TrainingPlanRepository.class), ids, coach,
                mock(InAppWorkoutHistory.class), TestClocks.utc(), transactions,
                new LoadProgression(), selfReports, mock(DailyCheckInService.class),
                mock(HeavyLegs.class), mock(org.springframework.context.ApplicationEventPublisher.class), NO_CATALOG, org.mockito.Mockito.mock(GymPain.class), mock(app.hybrx.service.GymCandidates.class))
                .finish(athlete, sessionId);

        assertThat(session.isFinished()).isTrue();
        assertThat(session.getNotes()).as("la nota della seduta").isEqualTo(NOTE);
        verify(selfReports).readAndRemember(eq(athlete), contains("ginocchio"), eq("workout"));
    }
}
