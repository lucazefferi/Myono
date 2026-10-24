package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.WorkoutExerciseLogView;
import app.hybrx.dto.WorkoutSessionView;
import app.hybrx.view.TemplatePages;

/**
 * <b>«+ Aggiungi serie» sotto un esercizio.</b>
 *
 * <p>29/09, con la fotografia di «Nuovo esercizio» fermo alla sua riga: <i>«non c'è la possibilità
 * di inserire nuove serie»</i>, e lo stesso giorno su tutti gli esercizi. Il bottone è un invio del modulo
 * dell'esercizio: quello che era scritto parte con lui. «Termina esercizio» è diventato «Concludi e salva
 * esercizio» (21/10), e dal 24/10 l'esercizio si conclude con la spunta dell'ultima serie ({@link ConcludeAnExerciseTest}).
 */
class AnAddedExerciseGetsMoreSetsTest {

    private final TrackerPages pages = new TrackerPages();
    private final WorkoutExerciseLogView added = TrackerPages.aggiunto();
    private final WorkoutExerciseLogView planned = TrackerPages.esercizio("Squat", 3);
    private final WorkoutSessionView workout = new WorkoutSessionView(UUID.randomUUID(), "Forza B",
            java.time.Instant.parse("2026-09-29T17:00:00Z"), null, null, null,
            List.of(planned, added), null);

    private String card(String page, WorkoutExerciseLogView exercise) {
        return TemplatePages.element(page, "id=\"session-exercise-" + exercise.id() + "\"");
    }

    @Test
    @DisplayName("ogni esercizio ha «+ Aggiungi serie» nel suo modulo")
    void everyExerciseGrows() {
        String page = pages.with(workout).open(workout.id()).page();

        for (WorkoutExerciseLogView exercise : List.of(added, planned)) {
            String form = TemplatePages.element(card(page, exercise), "id=\"exercise-form-" + exercise.id() + "\"");
            assertThat(form).contains("name=\"addSet\"").contains("Aggiungi serie");
        }
    }

    @Test
    @DisplayName("«Memorizza per prossime sedute» c'e' dove c'e' qualcosa di nuovo, con il segno per il server")
    void theKeepRowOnlyWhereThereIsSomethingNew() {
        String page = pages.with(workout).open(workout.id()).page();

        assertThat(card(page, added)).contains("Memorizza per prossime sedute")
                .contains("name=\"keep\"").contains("name=\"keepAsked\"");
        assertThat(card(page, planned)).as("della scheda, senza serie in piu'")
                .doesNotContain("name=\"keep\"").doesNotContain("name=\"keepAsked\"");

        WorkoutExerciseLogView grown = new WorkoutExerciseLogView(planned.id(), planned.exerciseName(), null, null,
                false, null, false, planned.sets(), false, null, true, true, null);
        WorkoutSessionView withGrown = new WorkoutSessionView(workout.id(), workout.planName(), workout.startedAt(),
                null, null, null, List.of(grown), null);
        String card = card(new TrackerPages().with(withGrown).open(withGrown.id()).page(), grown);
        assertThat(card).contains("name=\"keep\"").contains("checked");
    }

    @Test
    @DisplayName("la spunta si scrive solo con il segno che la riga c'era: una casella tolta non arriva affatto")
    void theTickIsWrittenOnlyWhenAsked() {
        pages.with(workout).keep(workout.id(), added.id(), false, true);
        org.mockito.Mockito.verify(pages.sessions).keepInPlan(TrackerPages.ATHLETE, workout.id(), added.id(), false);

        TrackerPages other = new TrackerPages();
        other.with(workout).keep(workout.id(), added.id(), false, false);
        org.mockito.Mockito.verify(other.sessions, never()).keepInPlan(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    @DisplayName("al tetto delle serie il bottone se ne va")
    void notPastTheCeiling() {
        List<app.hybrx.dto.WorkoutSetLogView> full = new ArrayList<>();
        for (int i = 0; i < app.hybrx.service.WorkoutSessionService.MAX_SETS_PER_EXERCISE; i++) {
            full.add(TrackerPages.serie(false));
        }
        WorkoutExerciseLogView fullOne = new WorkoutExerciseLogView(UUID.randomUUID(), "Curl", null, null,
                true, null, false, full);
        WorkoutSessionView session = new WorkoutSessionView(UUID.randomUUID(), "Forza B",
                java.time.Instant.parse("2026-09-29T17:00:00Z"), null, null, null, List.of(fullOne), null);

        assertThat(card(pages.with(session).open(session.id()).page(), fullOne)).doesNotContain("name=\"addSet\"");
    }

    @Test
    @DisplayName("«+ Aggiungi serie» salva, aggiunge, e rimanda la carta aperta")
    void addingASetAnswersWithTheCard() {
        TrackerPages.Answer answer = pages.with(workout).addSet(workout.id(), added.id(), true);

        verify(pages.sessions).saveExercise(TrackerPages.ATHLETE, workout.id(), added.id(),
                Map.of("addSet", "1"), null, null, null);
        verify(pages.sessions).addSet(TrackerPages.ATHLETE, workout.id(), added.id());
        verify(pages.sessions, never()).nextToOpen(TrackerPages.ATHLETE, workout.id(), added.id());
        assertThat(answer.view()).isEqualTo("fragments/workout-tracker :: exerciseCard");
        assertThat(answer.html()).contains("open=\"open\"");
        assertThat(answer.model()).as("«Esercizio salvato» e' la risposta del Salva, non di questo")
                .doesNotContainKey("savedExerciseId");
    }
}
