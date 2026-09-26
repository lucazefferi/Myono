package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.WorkoutSessionView;

/**
 * Il rifiuto di «Chiedi al coach» si legge nella carta dell'esercizio, accanto al bottone (26/09, P6).
 *
 * <p>Riprodotto nel browser prima della correzione, in locale dove il modello non c'è: con lo script
 * la risposta era la sola carta, che {@code gymError} non lo disegnava - il rifiuto non si vedeva da
 * nessuna parte; senza script la frase andava in cima alla pagina e l'ancora del redirect portava
 * all'inizio della carta, mille punti più giù (misurata a -1018 punti dallo schermo a 360). E un
 * esercizio tolto per oggi ha il bottone del coach ma non il modulo delle serie: la frase va accanto al
 * bottone, non nel modulo (critiche del piano, E5 ed E11).
 */
class TheCoachRefusalSitsInItsCardTest {

    private static final String REFUSAL = "Hybrx non è disponibile al momento.";

    private final TrackerPages pages = new TrackerPages();
    private final WorkoutSessionView open = TrackerPages.inCorso();

    /** La carta di questo esercizio nella pagina, dal suo tag d'apertura alla sua chiusura. */
    private static String card(String html, UUID exercise) {
        return app.hybrx.view.TemplatePages.element(html, "id=\"session-exercise-" + exercise + "\"");
    }

    @Test
    @DisplayName("con lo script: la frase nella carta scambiata, sopra al bottone del coach")
    void withTheScriptInTheSwappedCard() {
        UUID squat = open.exercises().get(0).id();
        pages.with(open).coachRefuses(open, squat, "gym.error.unavailable");

        TrackerPages.Answer answer = pages.feedback(open.id(), squat, true);

        assertThat(answer.view()).isEqualTo("fragments/workout-tracker :: exerciseCard");
        String html = answer.html();
        int sentence = html.indexOf(REFUSAL);
        assertThat(sentence).isPositive();
        String feedback = html.substring(html.indexOf("class=\"ai-feedback\""));
        assertThat(feedback).as("dentro al riquadro del coach, prima del suo bottone")
                .contains(REFUSAL);
        assertThat(feedback.indexOf(REFUSAL)).isLessThan(feedback.indexOf("/feedback\""));
    }

    @Test
    @DisplayName("su un esercizio tolto per oggi, che il modulo delle serie non ce l'ha")
    void onAnExerciseLeftOut() {
        UUID affondi = open.exercises().get(2).id();
        pages.with(open).coachRefuses(open, affondi, "gym.error.unavailable");

        String html = pages.feedback(open.id(), affondi, true).html();

        assertThat(html).doesNotContain("session-exercise-form").contains(REFUSAL);
    }

    @Test
    @DisplayName("senza script: nella carta di quell'esercizio e in nessun'altra, non in cima, e l'ancora è la frase")
    void withoutAScriptInItsCardOnly() {
        UUID rematore = open.exercises().get(1).id();
        pages.with(open).coachRefuses(open, rematore, "gym.error.unavailable");

        TrackerPages.Answer answer = pages.feedback(open.id(), rematore, false);

        assertThat(answer.view()).isEqualTo(
                "redirect:/sessions/" + open.id() + "#session-coach-refusal-" + rematore);
        String page = answer.pageAfterRedirect(open);
        assertThat(page.split(REFUSAL, -1).length - 1).as("una volta sola").isEqualTo(1);
        assertThat(card(page, rematore)).contains(REFUSAL)
                .contains("id=\"session-coach-refusal-" + rematore + "\"");
        assertThat(card(page, open.exercises().get(0).id())).doesNotContain(REFUSAL);
    }
}
