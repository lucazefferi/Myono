package app.hybrx.service;

import static app.hybrx.service.CatalogLinks.NO_CATALOG;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Map;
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
 * <b>«Concludi e salva esercizio»: contano le serie spuntate, e l'esercizio non si tocca più.</b>
 *
 * <p>Luca, 21/10, con la cattura dell'esecuzione di una scheda: un bottone sotto ogni esercizio, e sulle regole
 * <i>«solo le serie spuntate a destra contano come fatte, quelle non spuntate contano come non eseguite»</i>, poi
 * <i>«apre il successivo e tutti i valori dell'esercizio chiuso diventano non modificabili»</i>. Non modificabili per
 * il server, non solo per la pagina: una pagina rimasta aperta in un'altra scheda manda ancora i suoi campi.
 */
class AConcludedExerciseIsReadOnlyTest {

    private final UUID athlete = UUID.randomUUID();
    private final UUID sessionId = UUID.randomUUID();
    private WorkoutSession session;
    private WorkoutSessionService service;

    @BeforeEach
    void setUp() {
        WorkoutSessionRepository sessions = mock(WorkoutSessionRepository.class);
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(call -> UUID.randomUUID());
        service = new WorkoutSessionService(
                sessions, mock(TrainingPlanRepository.class), ids, mock(GymCoachService.class),
                mock(InAppWorkoutHistory.class), mock(AthleteClock.class), mock(TransactionTemplate.class),
                new LoadProgression(), mock(SelfReportNotes.class), mock(DailyCheckInService.class),
                mock(HeavyLegs.class), mock(org.springframework.context.ApplicationEventPublisher.class), NO_CATALOG,
                mock(GymPain.class), mock(GymCandidates.class));
        session = new WorkoutSession(sessionId, athlete, UUID.randomUUID(), "Push Day");
        when(sessions.findByIdAndUserId(sessionId, athlete)).thenReturn(Optional.of(session));
    }

    private WorkoutExerciseLog planned(String name, int sets) {
        WorkoutExerciseLog exercise = session.addExercise(UUID.randomUUID(), UUID.randomUUID(), name);
        for (int i = 0; i < sets; i++) {
            exercise.addSet(UUID.randomUUID(), "10", new BigDecimal("40"), (short) 90);
        }
        return exercise;
    }

    @Test
    @DisplayName("una serie non spuntata resta non fatta, anche con i numeri scritti")
    void onlyTheTickedSetsCount() {
        WorkoutExerciseLog squat = planned("Squat", 3);
        squat.getSets().get(0).toggle();

        service.concludeExercise(athlete, sessionId, squat.getId());

        assertThat(squat.isConcluded()).isTrue();
        assertThat(squat.getSets()).extracting(WorkoutSetLog::isCompleted).containsExactly(true, false, false);
        assertThat(squat.getSets()).as("le serie della scheda restano, non fatte: il coach legge cosa è saltato")
                .hasSize(3);
    }

    @Test
    @DisplayName("la successiva da fare è quella dopo, e dopo l'ultima non ce n'è")
    void theNextOneIsTheOneAfter() {
        WorkoutExerciseLog squat = planned("Squat", 1);
        WorkoutExerciseLog bench = planned("Panca", 1);
        WorkoutExerciseLog row = planned("Rematore", 1);

        assertThat(service.concludeExercise(athlete, sessionId, bench.getId())).contains(row.getId());
        assertThat(service.concludeExercise(athlete, sessionId, row.getId()))
                .as("dopo l'ultima si torna alla prima ancora aperta").contains(squat.getId());
        assertThat(service.concludeExercise(athlete, sessionId, squat.getId())).isEmpty();
    }

    @Test
    @DisplayName("concluso, il server non scrive più niente: numeri, spunte, serie in più, note")
    void nothingIsWrittenAfterwards() {
        WorkoutExerciseLog squat = planned("Squat", 2);
        WorkoutSetLog first = squat.getSets().get(0);
        service.concludeExercise(athlete, sessionId, squat.getId());

        assertThat(service.saveExercise(athlete, sessionId, squat.getId(),
                Map.of("weight-" + first.getId(), "100"), first.getId(), null, null))
                .isEqualTo(WorkoutSessionService.ExerciseSave.NOT_OPEN);
        assertThat(first.getWeightKg()).isEqualByComparingTo("40");
        assertThat(first.isCompleted()).isFalse();
        assertThat(service.addSet(athlete, sessionId, squat.getId())).isFalse();
        service.updateExerciseNote(athlete, sessionId, squat.getId(), "riscritta");
        assertThat(squat.getNote()).isNull();
        assertThat(squat.getSets()).hasSize(2);
    }

    @Test
    @DisplayName("un esercizio aggiunto perde le righe rimaste vuote, e tiene la prima se non ha scritto niente")
    void anAddedExerciseLeavesItsBlankRows() {
        WorkoutExerciseLog added = session.addExercise(UUID.randomUUID(), null, "Curl");
        added.addEmptySet(UUID.randomUUID());
        added.addEmptySet(UUID.randomUUID());
        added.getSets().get(0).update("12", new BigDecimal("14"), null);

        service.concludeExercise(athlete, sessionId, added.getId());

        assertThat(added.getSets()).hasSize(1);
        assertThat(added.getSets().get(0).isCompleted()).as("scritta ma non spuntata: non fatta").isFalse();

        WorkoutExerciseLog empty = session.addExercise(UUID.randomUUID(), null, "Nuovo esercizio");
        empty.addEmptySet(UUID.randomUUID());
        empty.addEmptySet(UUID.randomUUID());
        service.concludeExercise(athlete, sessionId, empty.getId());
        assertThat(empty.getSets()).hasSize(1);
    }

    @Test
    @DisplayName("concluso non si toglie, e su una seduta d'altri o chiusa non si conclude niente")
    void notRemovedNotSomebodyElses() {
        WorkoutExerciseLog added = session.addExercise(UUID.randomUUID(), null, "Curl");
        added.addEmptySet(UUID.randomUUID());
        service.concludeExercise(athlete, sessionId, added.getId());
        assertThat(service.removeAddedExercise(athlete, sessionId, added.getId())).isFalse();

        WorkoutExerciseLog squat = planned("Squat", 1);
        service.concludeExercise(UUID.randomUUID(), sessionId, squat.getId());
        assertThat(squat.isConcluded()).isFalse();
        session.finish();
        service.concludeExercise(athlete, sessionId, squat.getId());
        assertThat(squat.isConcluded()).isFalse();
    }
}
