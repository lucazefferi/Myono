package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.WorkoutExerciseLogView;
import app.myono.dto.WorkoutSessionView;
import app.myono.dto.WorkoutSetLogView;
import app.myono.model.WorkoutExerciseLog;
import app.myono.model.WorkoutSession;

/**
 * <b>Una serie aggiunta per sbaglio si toglie</b> (Luca, 08/10, su «Tirate al viso»): <i>«ho aggiunto una serie ma non devo
 * farla, però ora non posso cancellarla e rimane a conteggio nel totale delle serie. Sotto usa il numero della serie aggiunta
 * con una x per cancellarla, e solo dopo averla spuntata come fatta la x diventa il numero della serie»</i>.
 *
 * <p>Al posto del numero, una «×» che è un invio dello stesso modulo come «+ Aggiungi serie»; solo per una serie aggiunta in
 * seduta e non spuntata, e mai per l'ultima rimasta. Il controller e il modello sono quelli veri, la pagina è resa.
 */
class AnAddedSetByMistakeCanBeRemovedTest {

    private static WorkoutSetLogView set(boolean done, boolean added) {
        return new WorkoutSetLogView(UUID.randomUUID(), added ? null : "12", null, added ? null : (short) 90,
                "12", new BigDecimal("70"), (short) 90, done, added);
    }

    private static String rowsOf(String page, UUID exercise) {
        int card = page.indexOf("id=\"session-exercise-" + exercise + "\"");
        int grid = page.indexOf("session-grid session-grid-kg", card);
        return page.substring(grid, page.indexOf("session-refusal", grid) > 0 ? page.indexOf("session-add-set", grid)
                : page.indexOf("session-add-set", grid));
    }

    @Test
    @DisplayName("la «×» sta al posto del numero solo sulla serie aggiunta e non spuntata; spuntata torna il numero")
    void theCrossReplacesTheNumberUntilTheSetIsTicked() {
        WorkoutSetLogView first = set(true, false);
        WorkoutSetLogView second = set(true, false);
        WorkoutSetLogView mistaken = set(false, true);
        WorkoutSetLogView done = set(true, true);
        WorkoutExerciseLogView exercise = new WorkoutExerciseLogView(UUID.randomUUID(), "Tirate al viso", null, false,
                null, false, List.of(first, second, mistaken, done));
        WorkoutSessionView workout = new WorkoutSessionView(UUID.randomUUID(), "Metabolico",
                Instant.parse("2026-10-08T09:00:00Z"), null, null, null, List.of(exercise), null);

        String rows = rowsOf(new TrackerPages().with(workout).open(workout.id()).page(), exercise.id());

        assertThat(rows.split("class=\"session-row-x ", -1)).as("una sola «×»: la serie aggiunta e non spuntata").hasSize(2);
        // 29/12: added when the others were all done, it is the next one, and its row stands apart like any next set. The «×»
        // did not say so, and the frame of the row stretched over an empty band of 48 points without «Prossima».
        assertThat(rows).as("la riga aggiunta che è la prossima ha lo stacco, e la sua scritta")
                .containsPattern("class=\"session-row-x is-now is-gap\"[^>]*data-next=\"Prossima\"");
        assertThat(rows).contains("name=\"removeSet\" value=\"" + mistaken.id() + "\"")
                .doesNotContain("value=\"" + done.id() + "\"> ")
                .contains("Togli la serie 3");
        // I numeri: 1, 2 della scheda e 4 della serie aggiunta e spuntata; il 3 è la «×».
        assertThat(rows.split("class=\"session-row-n", -1)).as("tre numeri").hasSize(4);
    }

    @Test
    @DisplayName("l'ultima serie rimasta non ha la «×»: una carta senza serie non si compila più")
    void theLastSetCannotBeRemoved() {
        WorkoutExerciseLogView exercise = new WorkoutExerciseLogView(UUID.randomUUID(), "Nuovo esercizio", null, true,
                null, false, List.of(set(false, true)));
        WorkoutSessionView workout = new WorkoutSessionView(UUID.randomUUID(), "Libera",
                Instant.parse("2026-10-08T09:00:00Z"), null, null, null, List.of(exercise), null);

        assertThat(rowsOf(new TrackerPages().with(workout).open(workout.id()).page(), exercise.id()))
                .doesNotContain("session-row-x");
    }

    @Test
    @DisplayName("l'invio con removeSet toglie la serie, salva il resto e torna la carta")
    void thePostTakesTheSetAway() {
        WorkoutExerciseLogView exercise = TrackerPages.esercizio("Tirate al viso", 3);
        WorkoutSessionView workout = new WorkoutSessionView(UUID.randomUUID(), "Metabolico",
                Instant.parse("2026-10-08T09:00:00Z"), null, null, null, List.of(exercise), null);
        TrackerPages pages = new TrackerPages().with(workout);
        UUID setId = exercise.sets().get(2).id();

        TrackerPages.Answer answer = pages.save(workout.id(), exercise.id(), null, Map.of("removeSet", setId.toString()), true);

        verify(pages.sessions).removeSet(TrackerPages.ATHLETE, workout.id(), exercise.id(), setId);
        assertThat(answer.view()).isEqualTo("fragments/workout-tracker :: exerciseCard");

        TrackerPages other = new TrackerPages().with(workout);
        other.save(workout.id(), exercise.id(), null, Map.of("removeSet", "non-un-id"), true);
        verify(other.sessions, never()).removeSet(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("il modello toglie solo una serie aggiunta e non spuntata, e mai l'ultima")
    void theModelOnlyTakesAwayWhatWasAddedAndNotDone() {
        WorkoutSession session = new WorkoutSession(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "Gambe");
        WorkoutExerciseLog log = session.addExercise(UUID.randomUUID(), UUID.randomUUID(), "Squat");
        var planned = log.addSet(UUID.randomUUID(), "5", new BigDecimal("100"), (short) 120);
        var added = log.addEmptySet(UUID.randomUUID());
        var ticked = log.addEmptySet(UUID.randomUUID());
        ticked.toggle();

        assertThat(log.removeAddedSet(planned.getId())).as("una serie della scheda non si toglie da qui").isFalse();
        assertThat(log.removeAddedSet(ticked.getId())).as("una spuntata è successa").isFalse();
        assertThat(log.removeAddedSet(UUID.randomUUID())).as("un id che non c'è").isFalse();
        assertThat(log.removeAddedSet(added.getId())).isTrue();
        assertThat(log.getSets()).extracting(set -> set.getId()).containsExactly(planned.getId(), ticked.getId());

        var another = log.addEmptySet(UUID.randomUUID());
        assertThat(another.getPosition()).as("la serie nuova prende il massimo più uno").isGreaterThan(ticked.getPosition());

        WorkoutExerciseLog alone = session.addExercise(UUID.randomUUID(), null, "Libero");
        var only = alone.addEmptySet(UUID.randomUUID());
        assertThat(alone.removeAddedSet(only.getId())).as("mai l'ultima").isFalse();
    }
}
