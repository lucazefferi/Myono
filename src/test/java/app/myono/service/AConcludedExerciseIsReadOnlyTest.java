package app.myono.service;

import static app.myono.service.CatalogLinks.NO_CATALOG;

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

import app.myono.model.WorkoutExerciseLog;
import app.myono.model.WorkoutSession;
import app.myono.model.WorkoutSetLog;
import app.myono.repository.TrainingPlanRepository;
import app.myono.repository.WorkoutSessionRepository;
import app.myono.util.IdGenerator;

/**
 * <b>L'ultima spunta conclude l'esercizio, e un esercizio concluso non si tocca più.</b>
 *
 * <p>Luca, 21/10: <i>«apre il successivo e tutti i valori dell'esercizio chiuso diventano non modificabili»</i>, allora con
 * un bottone, «Concludi e salva esercizio». Il 24/10: <i>«è superfluo, l'esercizio è considerato terminato quando ha
 * spuntato tutte le serie»</i>. Non modificabili per il server, non solo per la pagina: una pagina rimasta aperta in
 * un'altra scheda manda ancora i suoi campi.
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

    /** Spunta una serie dalla pagina, come la spunta del tracker. */
    private WorkoutSessionService.ExerciseSave tick(WorkoutExerciseLog exercise, int set) {
        return service.saveExercise(athlete, sessionId, exercise.getId(), Map.of(),
                exercise.getSets().get(set).getId(), null, null);
    }

    /** Tutte le serie spuntate, una dopo l'altra: l'ultima conclude. */
    private void tickAll(WorkoutExerciseLog exercise) {
        for (int i = 0; i < exercise.getSets().size(); i++) {
            tick(exercise, i);
        }
    }

    @Test
    @DisplayName("finché manca una spunta l'esercizio resta aperto; l'ultima lo conclude")
    void theLastTickConcludes() {
        WorkoutExerciseLog squat = planned("Squat", 3);

        assertThat(tick(squat, 0)).isEqualTo(WorkoutSessionService.ExerciseSave.SAVED);
        assertThat(tick(squat, 2)).isEqualTo(WorkoutSessionService.ExerciseSave.SAVED);
        assertThat(squat.isConcluded()).isFalse();
        assertThat(tick(squat, 1)).as("l'ultima che mancava").isEqualTo(WorkoutSessionService.ExerciseSave.CONCLUDED);
        assertThat(squat.isConcluded()).isTrue();
        assertThat(squat.getSets()).extracting(WorkoutSetLog::isCompleted).containsExactly(true, true, true);
    }

    @Test
    @DisplayName("togliere una spunta non conclude, e i numeri scritti senza spunta nemmeno")
    void untickingOrTypingDoesNotConclude() {
        WorkoutExerciseLog squat = planned("Squat", 1);
        WorkoutSetLog only = squat.getSets().get(0);
        only.toggle();
        assertThat(tick(squat, 0)).as("la spunta tolta").isEqualTo(WorkoutSessionService.ExerciseSave.SAVED);
        assertThat(service.saveExercise(athlete, sessionId, squat.getId(), Map.of("weight-" + only.getId(), "50"), null,
                null, null)).isEqualTo(WorkoutSessionService.ExerciseSave.SAVED);
        assertThat(squat.isConcluded()).isFalse();
    }

    @Test
    @DisplayName("la successiva da aprire è quella dopo, e dopo l'ultima non ce n'è")
    void theNextOneIsTheOneAfter() {
        WorkoutExerciseLog squat = planned("Squat", 1);
        WorkoutExerciseLog bench = planned("Panca", 1);
        WorkoutExerciseLog row = planned("Rematore", 1);

        tickAll(bench);
        assertThat(service.nextToOpen(athlete, sessionId, bench.getId())).contains(row.getId());
        tickAll(row);
        assertThat(service.nextToOpen(athlete, sessionId, row.getId()))
                .as("dopo l'ultima si torna alla prima ancora aperta").contains(squat.getId());
        tickAll(squat);
        assertThat(service.nextToOpen(athlete, sessionId, squat.getId())).isEmpty();
        assertThat(service.nextToOpen(UUID.randomUUID(), sessionId, squat.getId())).as("una seduta d'altri").isEmpty();
    }

    @Test
    @DisplayName("concluso, il server non scrive più niente: numeri e note")
    void nothingIsWrittenAfterwards() {
        WorkoutExerciseLog squat = planned("Squat", 2);
        WorkoutSetLog first = squat.getSets().get(0);
        tickAll(squat);

        assertThat(service.saveExercise(athlete, sessionId, squat.getId(),
                Map.of("weight-" + first.getId(), "100"), null, null, null))
                .isEqualTo(WorkoutSessionService.ExerciseSave.NOT_OPEN);
        assertThat(first.getWeightKg()).isEqualByComparingTo("40");
        assertThat(first.isCompleted()).isTrue();
        service.updateExerciseNote(athlete, sessionId, squat.getId(), "riscritta");
        assertThat(squat.getNote()).isNull();
        assertThat(squat.getSets()).hasSize(2);
    }

    /**
     * Davide, 18/11: <i>«quando spunto una serie da sola chiude automaticamente l'esercizio come completato ma non
     * permette di aggiungere altre serie»</i>. La serie in più si può aggiungere anche dopo, e riapre l'esercizio.
     */
    @Test
    @DisplayName("una serie aggiunta a un esercizio concluso lo riapre; da un altro atleta o a seduta chiusa no")
    void aSetCanBeAddedAfterwards() {
        WorkoutExerciseLog squat = planned("Squat", 1);
        tickAll(squat);
        assertThat(squat.isConcluded()).isTrue();

        assertThat(service.addSet(UUID.randomUUID(), sessionId, squat.getId(), false)).as("non d'altri").isFalse();
        assertThat(service.addSet(athlete, sessionId, squat.getId(), false)).isTrue();
        assertThat(squat.getSets()).hasSize(2);
        assertThat(squat.isConcluded()).as("la serie nuova non e' spuntata: non e' piu' finito").isFalse();

        tick(squat, 1);
        assertThat(squat.isConcluded()).as("spuntata la nuova, di nuovo concluso").isTrue();
        session.finish();
        assertThat(service.addSet(athlete, sessionId, squat.getId(), false)).as("a seduta chiusa no").isFalse();
        assertThat(squat.getSets()).hasSize(2);
    }

    /** Luca, 24/10: <i>«Se tolgo una spunta si riapre»</i>. */
    @Test
    @DisplayName("una spunta tolta riapre l'esercizio concluso, senza scrivere i numeri; spuntata di nuovo, lo richiude")
    void anUntickReopens() {
        WorkoutExerciseLog squat = planned("Squat", 2);
        WorkoutSetLog first = squat.getSets().get(0);
        tickAll(squat);
        assertThat(squat.isConcluded()).isTrue();

        assertThat(service.saveExercise(athlete, sessionId, squat.getId(),
                Map.of("weight-" + first.getId(), "100"), first.getId(), null, null))
                .isEqualTo(WorkoutSessionService.ExerciseSave.SAVED);
        assertThat(first.isCompleted()).as("la spunta tolta").isFalse();
        assertThat(squat.isConcluded()).as("e l'esercizio di nuovo aperto").isFalse();
        assertThat(first.getWeightKg()).as("i numeri della carta chiusa non si scrivono").isEqualByComparingTo("40");

        assertThat(service.saveExercise(athlete, sessionId, squat.getId(), Map.of(), first.getId(), null, null))
                .isEqualTo(WorkoutSessionService.ExerciseSave.CONCLUDED);
        assertThat(squat.isConcluded()).isTrue();
        assertThat(service.saveExercise(UUID.randomUUID(), sessionId, squat.getId(), Map.of(), first.getId(), null, null))
                .as("non da un altro atleta").isEqualTo(WorkoutSessionService.ExerciseSave.NOT_OPEN);
        assertThat(first.isCompleted()).isTrue();
    }

    /** 28/12, Davide, on «Braccio singolo»: <i>«una sola spunta divisa in due [...] ogni tocco ne riempe mezza»</i>. */
    @Test
    @DisplayName("un lato alla volta: mezza spunta non conclude, la seconda metà sì, e un tocco in più svuota e riapre")
    void halfATickAtATime() {
        WorkoutExerciseLog curl = planned("Curl", 1);
        service.singleLimb(athlete, sessionId, curl.getId(), true);
        WorkoutSetLog only = curl.getSets().get(0);

        assertThat(tick(curl, 0)).isEqualTo(WorkoutSessionService.ExerciseSave.SAVED);
        assertThat(only.isCompleted()).as("un braccio solo non fa la serie").isFalse();
        assertThat(only.isLeftDone()).isTrue();

        assertThat(tick(curl, 0)).isEqualTo(WorkoutSessionService.ExerciseSave.CONCLUDED);
        assertThat(only.isCompleted()).isTrue();

        assertThat(tick(curl, 0)).isEqualTo(WorkoutSessionService.ExerciseSave.SAVED);
        assertThat(only.isLeftDone() || only.isRightDone()).as("vuota tutta, non metà").isFalse();
        assertThat(curl.isConcluded()).isFalse();
    }

    @Test
    @DisplayName("una riga aggiunta vuota e spuntata e' fatta, e resta; concluso non si toglie")
    void aTickedBlankRowStays() {
        WorkoutExerciseLog added = session.addExercise(UUID.randomUUID(), null, "Trazioni");
        added.addEmptySet(UUID.randomUUID());
        added.addEmptySet(UUID.randomUUID());
        tickAll(added);

        assertThat(added.isConcluded()).isTrue();
        assertThat(added.getSets()).as("un corpo libero senza numeri: fatto").hasSize(2)
                .allMatch(WorkoutSetLog::isCompleted);
        assertThat(service.removeAddedExercise(athlete, sessionId, added.getId())).isFalse();
    }

    @Test
    @DisplayName("su una seduta d'altri o chiusa la spunta non conclude niente")
    void notSomebodyElses() {
        WorkoutExerciseLog squat = planned("Squat", 1);
        assertThat(service.saveExercise(UUID.randomUUID(), sessionId, squat.getId(), Map.of(),
                squat.getSets().get(0).getId(), null, null)).isEqualTo(WorkoutSessionService.ExerciseSave.NOT_OPEN);
        assertThat(squat.isConcluded()).isFalse();
        session.finish();
        assertThat(tick(squat, 0)).isEqualTo(WorkoutSessionService.ExerciseSave.NOT_OPEN);
        assertThat(squat.isConcluded()).isFalse();
    }
}
