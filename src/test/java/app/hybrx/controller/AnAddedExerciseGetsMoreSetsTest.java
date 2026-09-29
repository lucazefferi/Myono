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
 * <b>«+ Aggiungi serie» e «Termina esercizio» sotto un esercizio aggiunto in palestra.</b>
 *
 * <p>29/09, con la fotografia di «Nuovo esercizio» fermo alla sua riga: <i>«non c'è la possibilità
 * di inserire nuove serie»</i>. I due bottoni sono invii del modulo dell'esercizio - quello che era
 * scritto parte con loro - e ci sono solo dove l'esercizio non viene dalla scheda: una serie in piu'
 * su un esercizio della scheda e' stata tolta di proposito («togli la possibilita' di aggiungere una
 * serie mentre la scheda e' in esecuzione»).
 */
class AnAddedExerciseGetsMoreSetsTest {

    private final TrackerPages pages = new TrackerPages();
    private final WorkoutExerciseLogView added = TrackerPages.aggiunto();
    private final WorkoutExerciseLogView planned = TrackerPages.esercizio("Squat", 3);
    private final WorkoutSessionView workout = new WorkoutSessionView(UUID.randomUUID(), "Forza B",
            java.time.Instant.parse("2026-09-29T17:00:00Z"), null, null, null, false,
            List.of(planned, added), null);

    private String card(String page, WorkoutExerciseLogView exercise) {
        return TemplatePages.element(page, "id=\"session-exercise-" + exercise.id() + "\"");
    }

    @Test
    @DisplayName("l'esercizio aggiunto ha «+ Aggiungi serie» dentro il suo modulo; quello della scheda no")
    void onlyTheAddedExerciseGrows() {
        String page = pages.with(workout).open(workout.id()).page();

        String form = TemplatePages.element(card(page, added), "id=\"exercise-form-" + added.id() + "\"");
        assertThat(form).contains("name=\"addSet\"").contains("Aggiungi serie");
        assertThat(card(page, planned)).doesNotContain("name=\"addSet\"").doesNotContain("name=\"finish\"");
    }

    @Test
    @DisplayName("«Termina esercizio» invia il modulo del suo esercizio, e quel modulo c'e'")
    void finishPointsAtAFormThatExists() {
        String card = card(pages.with(workout).open(workout.id()).page(), added);

        assertThat(card).contains("form=\"exercise-form-" + added.id() + "\"")
                .contains("id=\"exercise-form-" + added.id() + "\"")
                .contains("Termina esercizio");
        int finish = card.indexOf("name=\"finish\"");
        assertThat(finish).as("sotto la nota, sopra a «Rimuovi esercizio»")
                .isGreaterThan(card.indexOf("session-exercise-note"))
                .isLessThan(card.indexOf("session-exercise-remove"));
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
                java.time.Instant.parse("2026-09-29T17:00:00Z"), null, null, null, false, List.of(fullOne), null);

        assertThat(card(pages.with(session).open(session.id()).page(), fullOne)).doesNotContain("name=\"addSet\"");
    }

    @Test
    @DisplayName("«+ Aggiungi serie» salva, aggiunge, e rimanda la carta aperta")
    void addingASetAnswersWithTheCard() {
        TrackerPages.Answer answer = pages.with(workout).addSet(workout.id(), added.id(), true);

        verify(pages.sessions).saveExercise(TrackerPages.ATHLETE, workout.id(), added.id(),
                Map.of("addSet", "1"), null, null);
        verify(pages.sessions).addSet(TrackerPages.ATHLETE, workout.id(), added.id());
        verify(pages.sessions, never()).finishAddedExercise(TrackerPages.ATHLETE, workout.id(), added.id());
        assertThat(answer.view()).isEqualTo("fragments/workout-tracker :: exerciseCard");
        assertThat(answer.html()).contains("open=\"open\"");
        assertThat(answer.model()).as("«Esercizio salvato» e' la risposta del Salva, non di questo")
                .doesNotContainKey("savedExerciseId");
    }

    @Test
    @DisplayName("«Termina esercizio» salva, chiude l'esercizio, e la carta torna chiusa - anche senza script")
    void finishingAnswersWithTheCardClosed() {
        TrackerPages.Answer answer = pages.with(workout).finishExercise(workout.id(), added.id(), true);

        verify(pages.sessions).finishAddedExercise(TrackerPages.ATHLETE, workout.id(), added.id());
        String head = answer.html().substring(0, answer.html().indexOf("<summary"));
        assertThat(head).contains("session-exercise").doesNotContain("open=\"open\"");

        TrackerPages.Answer withoutScript = new TrackerPages().with(workout)
                .finishExercise(workout.id(), added.id(), false);
        assertThat(withoutScript.view()).startsWith("redirect:");
        assertThat(withoutScript.flash()).doesNotContainKey("openExerciseId");
    }
}
