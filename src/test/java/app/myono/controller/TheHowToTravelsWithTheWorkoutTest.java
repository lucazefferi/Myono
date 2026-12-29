package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.WorkoutExerciseLogView;
import app.myono.dto.WorkoutSessionView;

/**
 * «Come si esegue» nella carta dell'esercizio in esecuzione, con il testo della scheda (Luca, 12/10: <i>«durante la
 * creazione di una scheda di allenamento c'è la spiegazione di come eseguire l'allenamento. Inserisci un comando rapido
 * per ottenere la stessa identica spiegazione anche nella sezione per l'esecuzione»</i>). Resa per davvero, sulla
 * pagina intera e sulla carta sola che torna dopo una spunta: la spiegazione viaggia con il modello, e una carta
 * rimandata senza sparirebbe a metà seduta.
 */
class TheHowToTravelsWithTheWorkoutTest {

    private static final String HOW = "Piedi alla larghezza delle spalle.\nScendi sotto il parallelo.";

    @Test
    @DisplayName("la piega «Come si esegue» c'è, con il testo della scheda, sulla pagina e sulla carta sola")
    void theHowToIsOnTheCard() {
        WorkoutSessionView workout = TrackerPages.inCorso();
        WorkoutExerciseLogView squat = workout.exercises().get(0);
        WorkoutExerciseLogView rower = workout.exercises().get(1);
        WorkoutExerciseLogView leftOut = workout.exercises().get(2);
        TrackerPages pages = new TrackerPages().with(workout);
        when(pages.sessions.howTo(TrackerPages.ATHLETE, workout.id()))
                .thenReturn(Map.of(squat.id(), HOW, leftOut.id(), "Passo lungo."));

        String page = pages.open(workout.id()).page();
        String squatCard = card(page, squat.id().toString());
        assertThat(squatCard).contains("class=\"session-how\"").contains("Come si esegue")
                .contains(HOW);
        // Dal 26/10 i comandi stanno nella stessa riga sotto la testa della carta (dai mock la B): «Come si fa» per primo,
        // a sinistra. Dal 10/12 sono tre, con «Trend», e le scritte sono corte: «Come si fa», «Sostituisci».
        String tools = app.myono.view.TemplatePages.element(squatCard, "class=\"session-tools ");
        assertThat(tools).contains("Come si fa").contains("Sostituisci");
        assertThat(tools).as("nell'ordine in cui si vedono, «Variante» fra loro dal 29/12: chi li ascolta li trova uguali")
                .containsSubsequence("Come si fa", "Sostituisci", "Variante", "Trend");
        // Since 23/12 they sit under the name, beside the photo, before the sets (Luca: «I tre comandi in alto sotto nome
        // esercizio»); from 21/12 to then at the foot of the card.
        assertThat(squatCard.indexOf("session-tools")).as("sotto il nome, prima delle serie")
                .isPositive().isLessThan(squatCard.indexOf("session-grid"));
        assertThat(card(page, rower.id().toString())).as("senza spiegazione nella scheda, niente piega")
                .doesNotContain("session-how");
        assertThat(card(page, leftOut.id().toString())).as("tolto per oggi: non si esegue")
                .doesNotContain("session-how");

        String alone = pages.save(workout.id(), squat.id(), null, Map.of(), true).html();
        assertThat(alone).as("la carta che torna dopo una spunta la porta ancora").contains(HOW);
    }

    /** La carta di un esercizio, dal suo id alla fine del suo {@code <details>}. */
    private static String card(String page, String id) {
        int start = page.indexOf("id=\"session-exercise-" + id + "\"");
        assertThat(start).as("la carta c'è").isPositive();
        return page.substring(start, nextCard(page, start));
    }

    private static int nextCard(String page, int start) {
        int next = page.indexOf("id=\"session-exercise-", start + 10);
        return next < 0 ? page.length() : next;
    }
}
