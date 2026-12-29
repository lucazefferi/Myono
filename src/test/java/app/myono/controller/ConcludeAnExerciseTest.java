package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.WorkoutExerciseLogView;
import app.myono.dto.WorkoutSessionView;
import app.myono.service.WorkoutSessionService;
import app.myono.view.TemplatePages;

/**
 * <b>L'esercizio è concluso quando ha tutte le serie spuntate.</b>
 *
 * <p>Luca, 21/10: un bottone «Concludi e salva esercizio» sotto ogni esercizio, che lo chiudeva, apriva il successivo, e
 * da lì i valori non si modificavano più. Il 24/10: <i>«Concludi e salva esercizio è superfluo, l'esercizio è considerato
 * terminato quando ha spuntato tutte le serie»</i>. Il bottone non c'è più, e la spunta dell'ultima serie fa quello che
 * faceva lui: il tracker torna con la carta chiusa e la successiva aperta.
 */
class ConcludeAnExerciseTest {

    private final TrackerPages pages = new TrackerPages();
    private final WorkoutExerciseLogView squat = TrackerPages.esercizio("Squat", 3);
    private final WorkoutExerciseLogView bench = TrackerPages.esercizio("Panca", 3);
    private final WorkoutExerciseLogView added = TrackerPages.aggiunto();
    private final WorkoutSessionView workout = new WorkoutSessionView(UUID.randomUUID(), "Forza B",
            java.time.Instant.parse("2026-10-21T17:00:00Z"), null, null, null, List.of(squat, bench, added), null);

    private static String card(String page, WorkoutExerciseLogView exercise) {
        return TemplatePages.element(page, "id=\"session-exercise-" + exercise.id() + "\"");
    }

    private static String head(String card) {
        return card.substring(0, card.indexOf("<summary"));
    }

    @Test
    @DisplayName("nessun esercizio ha «Concludi e salva esercizio», ne' «Termina esercizio»")
    void theButtonIsGone() {
        String page = pages.with(workout).open(workout.id()).page();

        for (WorkoutExerciseLogView exercise : List.of(squat, bench, added)) {
            String form = TemplatePages.element(card(page, exercise), "id=\"exercise-form-" + exercise.id() + "\"");
            assertThat(form).contains("name=\"addSet\"").doesNotContain("name=\"conclude\"")
                    .doesNotContain("Concludi e salva esercizio");
        }
        assertThat(page).doesNotContain("name=\"finish\"").doesNotContain("Termina esercizio");
    }

    @Test
    @DisplayName("la spunta dell'ultima serie conclude, e risponde il tracker con la successiva aperta")
    void theLastTickAnswersWithTheNextOneOpen() {
        UUID last = squat.sets().get(2).id();
        when(pages.sessions.saveExercise(TrackerPages.ATHLETE, workout.id(), squat.id(), java.util.Map.of(), last, null,
                null)).thenReturn(WorkoutSessionService.ExerciseSave.CONCLUDED);
        when(pages.sessions.nextToOpen(TrackerPages.ATHLETE, workout.id(), squat.id())).thenReturn(Optional.of(bench.id()));
        WorkoutSessionView after = new WorkoutSessionView(workout.id(), workout.planName(), workout.startedAt(), null,
                null, null, List.of(TrackerPages.concluso(squat), bench, added), null);
        TrackerPages.Answer answer = pages.with(after).save(workout.id(), squat.id(), last, java.util.Map.of(), true);

        assertThat(answer.header("HX-Retarget")).isEqualTo("#workout-tracker");
        String html = answer.html();
        assertThat(head(card(html, squat))).doesNotContain("open=\"open\"");
        assertThat(head(card(html, bench))).contains("open=\"open\"").contains("data-next-exercise");

        TrackerPages withoutScript = new TrackerPages().with(after);
        when(withoutScript.sessions.saveExercise(TrackerPages.ATHLETE, workout.id(), squat.id(), java.util.Map.of(),
                last, null, null)).thenReturn(WorkoutSessionService.ExerciseSave.CONCLUDED);
        when(withoutScript.sessions.nextToOpen(TrackerPages.ATHLETE, workout.id(), squat.id()))
                .thenReturn(Optional.of(bench.id()));
        TrackerPages.Answer redirect = withoutScript.save(workout.id(), squat.id(), last, java.util.Map.of(), false);
        assertThat(redirect.view()).isEqualTo("redirect:/sessions/" + workout.id() + "#session-exercise-" + bench.id());
        assertThat(redirect.flash()).containsEntry("openExerciseId", bench.id());
    }

    @Test
    @DisplayName("una spunta che non e' l'ultima risponde con la carta sola, e non cerca la successiva")
    void anotherTickAnswersWithTheCard() {
        UUID first = squat.sets().get(0).id();
        when(pages.sessions.saveExercise(TrackerPages.ATHLETE, workout.id(), squat.id(), java.util.Map.of(), first, null,
                null)).thenReturn(WorkoutSessionService.ExerciseSave.SAVED);
        TrackerPages.Answer answer = pages.with(workout).save(workout.id(), squat.id(), first, java.util.Map.of(), true);

        assertThat(answer.header("HX-Retarget")).isNull();
        verify(pages.sessions, never()).nextToOpen(TrackerPages.ATHLETE, workout.id(), squat.id());
    }

    @Test
    @DisplayName("una carta conclusa si legge e non si scrive: campi in sola lettura e comandi spenti, le spunte accese per riaprirla")
    void aConcludedCardIsReadOnly() {
        WorkoutSessionView after = new WorkoutSessionView(workout.id(), workout.planName(), workout.startedAt(), null,
                null, null, List.of(TrackerPages.concluso(squat), bench), null);
        String card = card(pages.with(after).open(workout.id()).page(), squat);

        assertThat(head(card)).doesNotContain("open=\"open\"").contains("is-concluded");
        // Davide, 18/11: la serie in piu' si aggiunge anche dopo («+ Aggiungi serie» resta), e riapre l'esercizio.
        assertThat(card).contains("Concluso")
                .contains("name=\"addSet\"")
                .doesNotContain("session-swap-open");
        String form = TemplatePages.element(card, "id=\"exercise-form-" + squat.id() + "\"");
        assertThat(form.split("class=\"session-box\"", -1)).hasSize(10);
        assertThat(form.split("readonly=\"readonly\"", -1)).as("le nove scatole, tutte").hasSize(10);
        assertThat(form.split("class=\"plan-tick[ \"]", -1)).hasSize(4);
        // Luca, 24/10: «Se tolgo una spunta si riapre». Le spunte restano accese.
        for (String tick : form.split("class=\"plan-tick[ \"]", -1)) {
            assertThat(tick.substring(0, Math.min(tick.length(), tick.indexOf('>') + 1))).doesNotContain("disabled=\"disabled\"");
        }
    }
}
