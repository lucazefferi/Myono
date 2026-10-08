package app.hybrx.service;

import static app.hybrx.service.CatalogLinks.NO_CATALOG;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.support.TransactionTemplate;

import app.hybrx.model.WorkoutExerciseLog;
import app.hybrx.model.WorkoutSession;
import app.hybrx.repository.TrainingPlanRepository;
import app.hybrx.repository.WorkoutSessionRepository;
import app.hybrx.util.IdGenerator;

/**
 * Un esercizio aggiunto in palestra prende il nome che l'atleta gli scrive.
 *
 * <p>Giro 3 dello scan (M-5). Nasceva «Nuovo esercizio» e restava così: la carta non aveva il campo
 * che specifica e javadoc promettevano, e i massimali mettevano tutti gli esercizi aggiunti in un
 * record solo - un curl da 12 kg e uno squat da 100 sotto lo stesso nome.
 */
class AnExerciseAddedAtTheGymGetsItsNameTest {

    private final UUID athlete = UUID.randomUUID();
    private final UUID sessionId = UUID.randomUUID();
    private final WorkoutSession session = new WorkoutSession(sessionId, athlete, null, "Gambe A");
    private final WorkoutExerciseLog added =
            session.addExercise(UUID.randomUUID(), null, TrainingPlanService.NEW_EXERCISE_NAME);
    private final WorkoutExerciseLog planned =
            session.addExercise(UUID.randomUUID(), UUID.randomUUID(), "Squat");

    private WorkoutSessionService service() {
        WorkoutSessionRepository sessions = mock(WorkoutSessionRepository.class);
        when(sessions.findByIdAndUserId(sessionId, athlete)).thenReturn(Optional.of(session));
        return new WorkoutSessionService(sessions, mock(TrainingPlanRepository.class),
                mock(IdGenerator.class), mock(GymCoachService.class), mock(InAppWorkoutHistory.class),
                TestClocks.utc(), mock(TransactionTemplate.class), new LoadProgression(),
                mock(SelfReportNotes.class), mock(DailyCheckInService.class), mock(HeavyLegs.class),
                mock(ApplicationEventPublisher.class), NO_CATALOG, org.mockito.Mockito.mock(GymPain.class), mock(app.hybrx.service.GymCandidates.class));
    }

    @Test
    @DisplayName("l'esercizio aggiunto prende il nome, pulito come quelli della scheda")
    void theAddedExerciseIsRenamed() {
        service().saveExercise(athlete, sessionId, added.getId(), Map.of(), null, "  farmer   walk ", null);

        assertThat(added.getExerciseName()).isEqualTo("Farmer walk");
    }

    @Test
    @DisplayName("un esercizio della scheda no, e un nome vuoto o assente lascia quello che c'era")
    void onlyTheAddedOneAndOnlyWithAName() {
        WorkoutSessionService service = service();
        service.saveExercise(athlete, sessionId, planned.getId(), Map.of(), null, "Affondi", null);
        service.saveExercise(athlete, sessionId, added.getId(), Map.of(), null, "   ", null);
        service.saveExercise(athlete, sessionId, added.getId(), Map.of(), null, null, null);

        assertThat(planned.getExerciseName()).isEqualTo("Squat");
        assertThat(added.getExerciseName()).isEqualTo(TrainingPlanService.NEW_EXERCISE_NAME);
    }
}
