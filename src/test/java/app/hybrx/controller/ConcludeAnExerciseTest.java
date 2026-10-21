package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.WorkoutExerciseLogView;
import app.hybrx.dto.WorkoutSessionView;
import app.hybrx.view.TemplatePages;

/**
 * <b>«Concludi e salva esercizio» sotto ogni esercizio, nero, fra «+ Aggiungi serie» e «Trend carichi».</b>
 *
 * <p>Luca, 21/10, con la cattura dell'esecuzione e il posto cerchiato: il nome e il colore li ha scelti sul mock. Premuto,
 * l'esercizio si chiude, si apre il successivo, e i valori di quello chiuso non si modificano più. Prende il posto di
 * «Termina esercizio», che c'era solo sotto un esercizio aggiunto e spuntava le serie scritte: ora contano solo le
 * spuntate, per tutti.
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
    @DisplayName("ogni esercizio ha il bottone nel suo modulo, dopo «+ Aggiungi serie»; «Termina esercizio» non c'è più")
    void everyExerciseHasIt() {
        String page = pages.with(workout).open(workout.id()).page();

        for (WorkoutExerciseLogView exercise : List.of(squat, bench, added)) {
            String form = TemplatePages.element(card(page, exercise), "id=\"exercise-form-" + exercise.id() + "\"");
            assertThat(form).contains("name=\"conclude\"").contains("Concludi e salva esercizio");
            assertThat(form.indexOf("name=\"conclude\"")).isGreaterThan(form.indexOf("name=\"addSet\""));
        }
        assertThat(page).doesNotContain("name=\"finish\"").doesNotContain("Termina esercizio");
    }

    @Test
    @DisplayName("premuto, salva quello scritto, conclude, e risponde il tracker con la successiva aperta")
    void itAnswersWithTheNextOneOpen() {
        when(pages.sessions.concludeExercise(TrackerPages.ATHLETE, workout.id(), squat.id()))
                .thenReturn(Optional.of(bench.id()));
        WorkoutSessionView after = new WorkoutSessionView(workout.id(), workout.planName(), workout.startedAt(), null,
                null, null, List.of(TrackerPages.concluso(squat), bench, added), null);
        TrackerPages.Answer answer = pages.with(after).concludeExercise(workout.id(), squat.id(), true);

        verify(pages.sessions).saveExercise(TrackerPages.ATHLETE, workout.id(), squat.id(),
                java.util.Map.of("conclude", "1"), null, null, null);
        verify(pages.sessions).concludeExercise(TrackerPages.ATHLETE, workout.id(), squat.id());
        assertThat(answer.header("HX-Retarget")).isEqualTo("#workout-tracker");
        String html = answer.html();
        assertThat(head(card(html, squat))).doesNotContain("open=\"open\"");
        assertThat(head(card(html, bench))).contains("open=\"open\"").contains("data-next-exercise");

        TrackerPages withoutScript = new TrackerPages().with(after);
        when(withoutScript.sessions.concludeExercise(TrackerPages.ATHLETE, workout.id(), squat.id()))
                .thenReturn(Optional.of(bench.id()));
        TrackerPages.Answer redirect = withoutScript.concludeExercise(workout.id(), squat.id(), false);
        assertThat(redirect.view()).isEqualTo("redirect:/sessions/" + workout.id() + "#session-exercise-" + bench.id());
        assertThat(redirect.flash()).containsEntry("openExerciseId", bench.id());
    }

    @Test
    @DisplayName("una carta conclusa si legge e non si scrive: campi in sola lettura, spunte e comandi spenti")
    void aConcludedCardIsReadOnly() {
        WorkoutSessionView after = new WorkoutSessionView(workout.id(), workout.planName(), workout.startedAt(), null,
                null, null, List.of(TrackerPages.concluso(squat), bench), null);
        String card = card(pages.with(after).open(workout.id()).page(), squat);

        assertThat(head(card)).doesNotContain("open=\"open\"").contains("is-concluded");
        assertThat(card).contains("Concluso")
                .doesNotContain("name=\"conclude\"").doesNotContain("name=\"addSet\"")
                .doesNotContain("session-swap-open");
        String form = TemplatePages.element(card, "id=\"exercise-form-" + squat.id() + "\"");
        assertThat(form.split("class=\"session-box\"", -1)).hasSize(10);
        assertThat(form.split("readonly=\"readonly\"", -1)).as("le nove scatole, tutte").hasSize(10);
        assertThat(form.split("class=\"plan-tick\"", -1)).hasSize(4);
        assertThat(form.split("disabled=\"disabled\"", -1)).as("le tre spunte").hasSizeGreaterThanOrEqualTo(4);
    }
}
