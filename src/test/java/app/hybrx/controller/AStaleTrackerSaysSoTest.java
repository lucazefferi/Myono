package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.WorkoutSessionView;
import app.hybrx.service.WorkoutSessionService.ExerciseSave;

/**
 * Il tracker lasciato aperto su una seduta che è cambiata sotto: chiusa, sparita, o un esercizio che
 * non c'è più. E il rifiuto di un numero (26/09).
 *
 * <p>Tutti riprodotti nel browser, sull'app di prova, prima della correzione:
 * <ul>
 *   <li><b>chiusa</b> da un'altra scheda («Termina»): la spunta rispondeva con la carta in lettura,
 *       senza una parola, e il recupero partiva; l'uscita da un campo diceva «Esercizio salvato» su
 *       niente di salvato. Adesso il tracker intero con «Questo allenamento è già chiuso»;</li>
 *   <li><b>sparita</b> (eliminata altrove, o dalla spazzata): la risposta era {@code redirect:/plans},
 *       l'XHR lo seguiva e la pagina delle schede intera finiva dentro alla carta. Adesso
 *       {@code HX-Redirect};</li>
 *   <li><b>il tracker intero a una richiesta che puntava alla carta</b> andava dentro alla carta: due
 *       tracker, due contatori che corrono. Adesso {@code HX-Retarget} e {@code HX-Reswap}, che
 *       vincono anche sull'{@code hx-swap="none"} dei campi (critiche del piano, E1);</li>
 *   <li><b>«Rimuovi esercizio»</b> raddoppiava la pagina (P12): il modulo punta al tracker.</li>
 * </ul>
 * Una richiesta HTMX non riceve mai un {@code redirect:}.
 */
class AStaleTrackerSaysSoTest {

    private final TrackerPages pages = new TrackerPages();
    private final WorkoutSessionView open = TrackerPages.inCorso();
    private final UUID squat = open.exercises().get(0).id();
    private final UUID firstSet = open.exercises().get(0).sets().get(0).id();

    /** Le azioni su una carta, tutte: ognuna con lo script. */
    private List<BiFunction<UUID, UUID, TrackerPages.Answer>> cardActions() {
        return List.of(
                (s, e) -> pages.save(s, e, firstSet, Map.of(), true),
                (s, e) -> pages.save(s, e, null, Map.of("reps-" + firstSet, "9"), true),
                (s, e) -> pages.note(s, e, true),
                (s, e) -> pages.feedback(s, e, true),
                (s, e) -> pages.confirmRaise(s, e, true),
                (s, e) -> pages.declineRaise(s, e, true));
    }

    @Test
    @DisplayName("seduta chiusa: ogni azione su una carta risponde con il tracker intero, sul tracker, e dice perché")
    void aClosedWorkoutAnswersWithTheRecap() {
        WorkoutSessionView closed = TrackerPages.chiusa(open);
        pages.with(closed);
        when(pages.sessions.saveExercise(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(ExerciseSave.NOT_OPEN);

        for (BiFunction<UUID, UUID, TrackerPages.Answer> action : cardActions()) {
            TrackerPages.Answer answer = action.apply(closed.id(), squat);
            assertThat(answer.view()).isEqualTo("fragments/workout-tracker :: tracker");
            assertThat(answer.header("HX-Retarget")).isEqualTo("#workout-tracker");
            assertThat(answer.header("HX-Reswap")).isEqualTo("outerHTML");
            assertThat(answer.model()).containsEntry("gymError", WorkoutSessionController.ALREADY_CLOSED)
                    .doesNotContainKey("oobCounter")
                    .doesNotContainKey("errorExerciseId");

            String html = answer.html();
            assertThat(html)
                    .contains("Questo allenamento è già chiuso")
                    .contains("session-done-title")
                    .as("un tracker solo, e nessun contatore che corre")
                    .doesNotContain("data-session-running")
                    .doesNotContain("hx-swap-oob");
            assertThat(html.split("id=\"workout-tracker\"", -1).length - 1).isEqualTo(1);
            assertThat(html.split("id=\"session-sets-done\"", -1).length - 1).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("seduta chiusa, senza script: la pagina della seduta con la frase, non l'ancora di una carta che non c'è")
    void aClosedWorkoutWithoutAScript() {
        WorkoutSessionView closed = TrackerPages.chiusa(open);
        pages.with(closed);
        when(pages.sessions.saveExercise(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(ExerciseSave.NOT_OPEN);

        TrackerPages.Answer answer = pages.save(closed.id(), squat, firstSet, Map.of(), false);

        assertThat(answer.view()).isEqualTo("redirect:/sessions/" + closed.id());
        assertThat(answer.flash()).containsEntry("gymError", WorkoutSessionController.ALREADY_CLOSED);
        assertThat(answer.pageAfterRedirect(closed)).contains("Questo allenamento è già chiuso");
    }

    /**
     * Le azioni che rispondono con il tracker intero e scrivono solo su una seduta aperta: «Rimuovi
     * esercizio», le gambe pesanti, «Aggiungi un esercizio», la nota della seduta. Rispondevano con il
     * riepilogo e nessuna frase, mentre quelle di una carta dicevano «già chiuso» (verifiche del server
     * D2 e delle prove, 26/09).
     */
    @Test
    @DisplayName("seduta chiusa: anche rimuovi, gambe pesanti, aggiungi e la nota dicono «già chiuso»")
    void aClosedWorkoutSaysSoOnEveryWrite() {
        WorkoutSessionView closed = TrackerPages.chiusa(open);
        pages.with(closed);
        List<java.util.function.Function<Boolean, TrackerPages.Answer>> writes = List.of(
                htmx -> pages.remove(closed.id(), squat, htmx),
                htmx -> pages.legs(closed.id(), squat, "LEAVE_OUT", htmx),
                htmx -> pages.add(closed.id(), htmx),
                htmx -> pages.sessionNote(closed.id(), htmx));

        for (var write : writes) {
            TrackerPages.Answer withScript = write.apply(true);
            assertThat(withScript.view()).isEqualTo("fragments/workout-tracker :: tracker");
            assertThat(withScript.model()).containsEntry("gymError", WorkoutSessionController.ALREADY_CLOSED);
            assertThat(withScript.html()).contains("Questo allenamento è già chiuso");

            TrackerPages.Answer without = write.apply(false);
            assertThat(without.view()).isEqualTo("redirect:/sessions/" + closed.id());
            assertThat(without.flash()).containsEntry("gymError", WorkoutSessionController.ALREADY_CLOSED)
                    .doesNotContainKeys("openExerciseId", "sessionNoteSaved");
        }
    }

    /** E su una seduta aperta nessuna di loro lo dice: la frase e' per la seduta chiusa, e basta. */
    @Test
    @DisplayName("seduta aperta: rimuovi, gambe pesanti, aggiungi e la nota non dicono «già chiuso»")
    void anOpenWorkoutSaysNothingOfTheKind() {
        pages.with(open);

        assertThat(pages.remove(open.id(), squat, true).model()).containsEntry("gymError", null);
        assertThat(pages.legs(open.id(), squat, "LEAVE_OUT", true).model()).containsEntry("gymError", null);
        assertThat(pages.add(open.id(), true).model()).containsEntry("gymError", null);
        assertThat(pages.remove(open.id(), squat, false).flash()).doesNotContainKey("gymError");
    }

    @Test
    @DisplayName("seduta sparita: HX-Redirect alla libreria, e nessun redirect: a una richiesta HTMX")
    void aGoneWorkoutNavigates() {
        UUID gone = UUID.randomUUID();
        pages.gone(gone);
        when(pages.sessions.saveExercise(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(ExerciseSave.NOT_OPEN);

        List<TrackerPages.Answer> answers = new java.util.ArrayList<>();
        for (BiFunction<UUID, UUID, TrackerPages.Answer> action : cardActions()) {
            answers.add(action.apply(gone, squat));
        }
        answers.add(pages.remove(gone, squat, true));
        answers.add(pages.moveTo(gone, java.time.LocalDateTime.of(2026, 9, 25, 18, 0), true));
        answers.add(pages.duration(gone, 60, true));
        answers.add(pages.finish(gone, true));

        for (TrackerPages.Answer answer : answers) {
            assertThat(answer.view()).as("niente da rendere, niente redirect: da seguire").isNull();
            assertThat(answer.header("HX-Redirect")).isEqualTo("/allenamento");
            assertThat(answer.response().getStatus()).isEqualTo(204);
        }
    }

    @Test
    @DisplayName("un esercizio che non c'è più: il tracker intero, sul tracker")
    void aGoneExerciseAnswersWithTheTracker() {
        pages.with(open);

        TrackerPages.Answer answer = pages.save(open.id(), UUID.randomUUID(), null, Map.of(), true);

        assertThat(answer.view()).isEqualTo("fragments/workout-tracker :: tracker");
        assertThat(answer.header("HX-Retarget")).isEqualTo("#workout-tracker");
        assertThat(answer.model()).doesNotContainKey("oobCounter");
    }

    @Test
    @DisplayName("una carta che c'è: la carta sola, con il contatore fuori banda, e nessun header")
    void anOpenCardIsTheCard() {
        pages.with(open);

        TrackerPages.Answer answer = pages.save(open.id(), squat, firstSet, Map.of(), true);

        assertThat(answer.view()).isEqualTo("fragments/workout-tracker :: exerciseCard");
        assertThat(answer.header("HX-Retarget")).isNull();
        assertThat(answer.model()).containsEntry("oobCounter", true);
    }

    @Test
    @DisplayName("un numero rifiutato con lo script: 422, niente vista, niente scritto da mostrare")
    void aRefusedFigureIs422() {
        pages.with(open);
        when(pages.sessions.saveExercise(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(ExerciseSave.REFUSED);

        TrackerPages.Answer answer = pages.save(open.id(), squat, null, Map.of("weight-" + firstSet, "1025"), true);

        assertThat(answer.view()).isNull();
        assertThat(answer.response().getStatus()).isEqualTo(422);
        assertThat(answer.response().getContentAsByteArray()).isEmpty();
        assertThat(answer.model()).as("e niente «Esercizio salvato»").doesNotContainKey("savedExerciseId");
    }

    @Test
    @DisplayName("un numero rifiutato senza script: la carta, con la frase sotto le sue serie e non in cima")
    void aRefusedFigureWithoutAScript() {
        pages.with(open);
        when(pages.sessions.saveExercise(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(ExerciseSave.REFUSED);

        TrackerPages.Answer answer = pages.save(open.id(), squat, null, Map.of("weight-" + firstSet, "5000"), false);

        assertThat(answer.view()).isEqualTo("redirect:/sessions/" + open.id() + "#session-refusal-" + squat);
        assertThat(answer.flash()).containsEntry("gymError", WorkoutSessionController.SET_REFUSED)
                .containsEntry("errorExerciseId", squat).containsEntry("errorAt", "sets")
                .doesNotContainKey("savedExerciseId");
        String page = answer.pageAfterRedirect(open);
        int card = page.indexOf("id=\"session-exercise-" + squat + "\"");
        int other = page.indexOf("id=\"session-exercise-" + open.exercises().get(1).id() + "\"");
        // La frase resa, non quella che ogni modulo porta in data-refused per lo script.
        int sentence = page.indexOf("id=\"session-refusal-" + squat + "\"");
        assertThat(sentence).as("la frase c'è").isPositive();
        assertThat(sentence).as("nella carta dell'esercizio, e non in cima").isBetween(card, other);
        assertThat(page.substring(card, sentence)).as("sotto la griglia delle serie").contains("session-grid");
        assertThat(app.hybrx.view.TemplatePages.element(page, "id=\"session-refusal-" + squat + "\""))
                .contains("Un numero di questo esercizio non si può salvare");
        assertThat(page.split("class=\"alert alert-error", -1).length - 1).as("una frase sola nella pagina")
                .isEqualTo(1);
    }

    @Test
    @DisplayName("«Rimuovi esercizio» punta al tracker, che è quello che gli torna")
    void removingAnExerciseAimsAtTheTracker() {
        WorkoutSessionView withAdded = new WorkoutSessionView(open.id(), open.planName(), open.startedAt(),
                null, null, null, List.of(open.exercises().get(0), TrackerPages.aggiunto()), null);
        pages.with(withAdded);

        String card = pages.save(withAdded.id(), withAdded.exercises().get(1).id(), null, Map.of(), true).html();
        String remove = card.substring(card.lastIndexOf("<form", card.indexOf("/delete\"")));
        remove = remove.substring(0, remove.indexOf('>'));
        assertThat(remove).contains("hx-target=\"#workout-tracker\"").contains("hx-swap=\"outerHTML\"");
        assertThat(pages.remove(withAdded.id(), withAdded.exercises().get(1).id(), true).view())
                .isEqualTo("fragments/workout-tracker :: tracker");
    }
}
