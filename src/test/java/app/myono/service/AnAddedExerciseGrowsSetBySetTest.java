package app.myono.service;

import static app.myono.service.CatalogLinks.NO_CATALOG;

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

import app.myono.model.WorkoutExerciseLog;
import app.myono.model.WorkoutSession;
import app.myono.model.WorkoutSetLog;
import app.myono.repository.TrainingPlanRepository;
import app.myono.repository.WorkoutSessionRepository;
import app.myono.util.IdGenerator;

/**
 * <b>Un esercizio aggiunto in palestra cresce una serie alla volta, e si chiude.</b>
 *
 * <p>Segnalato il 29/09, con la fotografia di «Nuovo esercizio» e la sua serie sola: <i>«non c'è la
 * possibilità di inserire nuove serie»</i>. Nasceva con una riga vuota e restava con quella. Chiesto:
 * sotto le serie «+ Aggiungi serie», che ne mette un'altra vuota. «Termina esercizio» è diventato «Concludi e
 * salva esercizio» il 21/10 ({@link AConcludedExerciseIsReadOnlyTest}).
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
                mock(HeavyLegs.class), mock(org.springframework.context.ApplicationEventPublisher.class), NO_CATALOG, org.mockito.Mockito.mock(GymPain.class), mock(app.myono.service.GymCandidates.class));
        session = new WorkoutSession(sessionId, athlete, UUID.randomUUID(), "Push Day");
        when(sessions.findByIdAndUserId(sessionId, athlete)).thenReturn(Optional.of(session));
    }

    private WorkoutExerciseLog added() {
        WorkoutExerciseLog exercise = session.addExercise(UUID.randomUUID(), null, "Nuovo esercizio");
        exercise.addEmptySet(UUID.randomUUID());
        return exercise;
    }

    @Test
    @DisplayName("«Copia serie precedente» ripete ripetute, chili e recupero dell'ultima, da spuntare")
    void aCopiedSetRepeatsTheLastOne() {
        WorkoutExerciseLog exercise = added();
        exercise.getSets().get(0).update("8", new java.math.BigDecimal("60"), (short) 90);

        assertThat(service.addSet(athlete, sessionId, exercise.getId(), true)).isTrue();

        WorkoutSetLog copy = exercise.getSets().get(1);
        assertThat(copy.getReps()).isEqualTo("8");
        assertThat(copy.getWeightKg()).isEqualByComparingTo("60");
        assertThat(copy.getRestSeconds()).isEqualTo((short) 90);
        assertThat(copy.isCompleted()).isFalse();
    }

    @Test
    @DisplayName("«+ Aggiungi serie» mette in fondo una serie vuota, senza piano e non spuntata")
    void aSetIsAddedEmptyAtTheEnd() {
        WorkoutExerciseLog exercise = added();

        assertThat(service.addSet(athlete, sessionId, exercise.getId(), false)).isTrue();
        assertThat(service.addSet(athlete, sessionId, exercise.getId(), false)).isTrue();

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
            assertThat(service.addSet(athlete, sessionId, exercise.getId(), false)).isTrue();
        }

        assertThat(service.addSet(athlete, sessionId, exercise.getId(), false)).isFalse();
        assertThat(exercise.getSets()).hasSize(WorkoutSessionService.MAX_SETS_PER_EXERCISE);
    }

    @Test
    @DisplayName("anche un esercizio della scheda cresce (29/09); una seduta chiusa no")
    void anyExerciseOfAnOpenWorkout() {
        WorkoutExerciseLog planned = session.addExercise(UUID.randomUUID(), UUID.randomUUID(), "Panca piana");
        planned.addSet(UUID.randomUUID(), "8", new BigDecimal("60"), (short) 90);
        assertThat(service.addSet(athlete, sessionId, planned.getId(), false)).isTrue();
        assertThat(planned.getSets()).hasSize(2);

        WorkoutExerciseLog exercise = added();
        session.finish();
        assertThat(service.addSet(athlete, sessionId, exercise.getId(), false)).isFalse();
    }

    @Test
    @DisplayName("un'altra persona non aggiunge serie alla seduta di questo atleta")
    void notSomebodyElses() {
        WorkoutExerciseLog exercise = added();

        assertThat(service.addSet(UUID.randomUUID(), sessionId, exercise.getId(), false)).isFalse();
        assertThat(exercise.getSets()).hasSize(1);
    }
}

