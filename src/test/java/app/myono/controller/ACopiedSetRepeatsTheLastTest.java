package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.WorkoutExerciseLogView;
import app.myono.dto.WorkoutSessionView;
import app.myono.model.WorkoutExerciseLog;
import app.myono.model.WorkoutSession;

/**
 * «Copia serie precedente» (21/12, Luca: «un comando "Copia serie precedente" che duplica la serie di sopra uguale»): beside
 * «Aggiungi serie», the new set repeats the last one's repetitions, load and rest, still to tick and with no plan.
 */
class ACopiedSetRepeatsTheLastTest {

    @Test
    @DisplayName("la serie copiata ripete ripetizioni, kg e recupero dell'ultima, non spuntata e senza piano")
    void theCopyRepeatsTheLastSet() {
        WorkoutSession session = new WorkoutSession(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "Petto");
        WorkoutExerciseLog log = session.addExercise(UUID.randomUUID(), UUID.randomUUID(), "Pectoral machine");
        log.addSet(UUID.randomUUID(), "10", new BigDecimal("50"), (short) 90);
        var last = log.addSet(UUID.randomUUID(), "8", new BigDecimal("63"), (short) 120);
        last.toggle();

        var copy = log.copyLastSet(UUID.randomUUID());

        assertThat(copy.getReps()).isEqualTo("8");
        assertThat(copy.getWeightKg()).isEqualByComparingTo("63");
        assertThat(copy.getRestSeconds()).isEqualTo((short) 120);
        assertThat(copy.isCompleted()).as("da spuntare").isFalse();
        assertThat(copy.isAddedDuringSession()).as("senza piano, come una serie aggiunta").isTrue();
        assertThat(copy.getPlannedReps()).isNull();
        assertThat(copy.getPosition()).isGreaterThan(last.getPosition());
    }

    @Test
    @DisplayName("la carta ha i due comandi, e l'invio con «copy» chiede la copia")
    void theCardOffersItAndThePostAsksForIt() {
        WorkoutExerciseLogView exercise = TrackerPages.esercizio("Pectoral machine", 3);
        WorkoutSessionView workout = new WorkoutSessionView(UUID.randomUUID(), "Petto",
                Instant.parse("2026-12-21T13:00:00Z"), null, null, null, List.of(exercise), null);
        TrackerPages pages = new TrackerPages().with(workout);

        String page = pages.open(workout.id()).page();
        assertThat(page).contains("name=\"addSet\" value=\"copy\"").contains("Copia serie precedente")
                .contains("name=\"addSet\" value=\"1\"");

        pages.copySet(workout.id(), exercise.id());
        verify(pages.sessions).addSet(TrackerPages.ATHLETE, workout.id(), exercise.id(), true);
    }
}
