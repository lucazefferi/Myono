package app.hybrx.service;

import static app.hybrx.service.CatalogLinks.NO_CATALOG;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;

import app.hybrx.model.WorkoutExerciseLog;
import app.hybrx.model.WorkoutSession;
import app.hybrx.model.WorkoutSetLog;
import app.hybrx.repository.TrainingPlanRepository;
import app.hybrx.repository.WorkoutSessionRepository;
import app.hybrx.util.IdGenerator;

/**
 * <b>Un esercizio aggiunto in palestra cresce una serie alla volta, e si chiude.</b>
 *
 * <p>Segnalato il 29/09, con la fotografia di «Nuovo esercizio» e la sua serie sola: <i>«non c'è la
 * possibilità di inserire nuove serie»</i>. Nasceva con una riga vuota e restava con quella. Chiesto:
 * sotto le serie «+ Aggiungi serie», che ne mette un'altra vuota, e in fondo «Termina esercizio».
 */
class AnAddedExerciseGrowsSetBySetTest {

    private final UUID athlete = UUID.randomUUID();
    private final UUID sessionId = UUID.randomUUID();
    private WorkoutSession session;
    private WorkoutSessionService service;

    @BeforeEach
    void setUp() {
        WorkoutSessionRepository sessions = mock(WorkoutSessionRepository.class);
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(call -> UUID.randomUUID());
        AthleteClock clock = mock(AthleteClock.class);
        service = new WorkoutSessionService(
                sessions, mock(TrainingPlanRepository.class), ids, mock(GymCoachService.class),
                mock(InAppWorkoutHistory.class), clock, mock(TransactionTemplate.class),
                new LoadProgression(), mock(SelfReportNotes.class), mock(DailyCheckInService.class),
                mock(HeavyLegs.class), mock(org.springframework.context.ApplicationEventPublisher.class), NO_CATALOG, org.mockito.Mockito.mock(GymPain.class), mock(app.hybrx.service.GymCandidates.class));
        session = new WorkoutSession(sessionId, athlete, UUID.randomUUID(), "Push Day");
        when(sessions.findByIdAndUserId(sessionId, athlete)).thenReturn(Optional.of(session));
    }

    private WorkoutExerciseLog added() {
        WorkoutExerciseLog exercise = session.addExercise(UUID.randomUUID(), null, "Nuovo esercizio");
        exercise.addEmptySet(UUID.randomUUID());
        return exercise;
    }

    @Test
    @DisplayName("«+ Aggiungi serie» mette in fondo una serie vuota, senza piano e non spuntata")
    void aSetIsAddedEmptyAtTheEnd() {
        WorkoutExerciseLog exercise = added();

        assertThat(service.addSet(athlete, sessionId, exercise.getId())).isTrue();
        assertThat(service.addSet(athlete, sessionId, exercise.getId())).isTrue();

        assertThat(exercise.getSets()).hasSize(3);
        WorkoutSetLog last = exercise.getSets().get(2);
        assertThat(last.getPosition()).isEqualTo((short) 3);
        assertThat(last.getReps()).isNull();
        assertThat(last.getPlannedReps()).isNull();
        assertThat(last.isCompleted()).isFalse();
    }

    @Test
    @DisplayName("fino al tetto delle serie, e non oltre: un bottone si può premere in un giro")
    void notPastTheCeiling() {
        WorkoutExerciseLog exercise = added();
        for (int i = 1; i < WorkoutSessionService.MAX_SETS_PER_EXERCISE; i++) {
            assertThat(service.addSet(athlete, sessionId, exercise.getId())).isTrue();
        }

        assertThat(service.addSet(athlete, sessionId, exercise.getId())).isFalse();
        assertThat(exercise.getSets()).hasSize(WorkoutSessionService.MAX_SETS_PER_EXERCISE);
    }

    @Test
    @DisplayName("anche un esercizio della scheda cresce (29/09); una seduta chiusa no")
    void anyExerciseOfAnOpenWorkout() {
        WorkoutExerciseLog planned = session.addExercise(UUID.randomUUID(), UUID.randomUUID(), "Panca piana");
        planned.addSet(UUID.randomUUID(), "8", new BigDecimal("60"), (short) 90);
        assertThat(service.addSet(athlete, sessionId, planned.getId())).isTrue();
        assertThat(planned.getSets()).hasSize(2);

        WorkoutExerciseLog exercise = added();
        session.finish();
        assertThat(service.addSet(athlete, sessionId, exercise.getId())).isFalse();
    }

    @Test
    @DisplayName("un'altra persona non aggiunge serie alla seduta di questo atleta")
    void notSomebodyElses() {
        WorkoutExerciseLog exercise = added();

        assertThat(service.addSet(UUID.randomUUID(), sessionId, exercise.getId())).isFalse();
        assertThat(exercise.getSets()).hasSize(1);
    }

    @Test
    @DisplayName("«Termina esercizio» spunta le serie scritte e toglie quelle rimaste vuote")
    void finishingTicksWhatWasWrittenAndDropsTheBlanks() {
        WorkoutExerciseLog exercise = added();
        service.addSet(athlete, sessionId, exercise.getId());
        service.addSet(athlete, sessionId, exercise.getId());
        exercise.getSets().get(0).update("10", new BigDecimal("40"), (short) 90);
        exercise.getSets().get(0).toggle();
        exercise.getSets().get(1).update("10", new BigDecimal("42.5"), null);

        assertThat(service.finishAddedExercise(athlete, sessionId, exercise.getId())).isTrue();

        assertThat(exercise.getSets()).hasSize(2)
                .allMatch(WorkoutSetLog::isCompleted, "spuntata");
        assertThat(exercise.getSets().get(0).getCompletedAt())
                .as("una serie gia' spuntata resta com'era, non si stacca e riattacca")
                .isNotNull();
    }

    @Test
    @DisplayName("terminato senza aver scritto niente, l'esercizio tiene la sua riga vuota")
    void anExerciseWithNothingWrittenKeepsItsRow() {
        WorkoutExerciseLog exercise = added();
        service.addSet(athlete, sessionId, exercise.getId());

        service.finishAddedExercise(athlete, sessionId, exercise.getId());

        assertThat(exercise.getSets()).hasSize(1);
        assertThat(exercise.getSets().get(0).isCompleted()).isFalse();
    }
}
