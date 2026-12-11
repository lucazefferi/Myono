package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.WorkoutSessionView;
import app.myono.view.TemplatePages;

/**
 * Una seduta finita si legge dall'alto: la testata ferma, «Cosa hai fatto» con la scheda corta (dall'11/12, Davide: «deve
 * essere mostrata la scheda corta, con in grigio spenti gli esercizi non fatti»; dal 21/10 erano le carte dell'esecuzione
 * chiuse), la domanda sugli esercizi aggiunti, e la carta «La seduta» - la nota, il riepilogo del
 * coach, «Chiedi al coach», e <b>«Elimina» in fondo</b>: quello che distrugge sta in fondo.
 *
 * <p>Il volume torna, come chiesto da Luca il 21/10: <i>«ogni esercizio deve mostrare nella card il totale dei kg
 * sollevati»</i> (D9 lo aveva lasciato fuori il 26/09). I minuti accanto a «Cosa hai fatto» restano fuori: li dice la
 * testata.
 */
class AFinishedWorkoutReadsTest {

    private final TrackerPages pages = new TrackerPages();
    private final WorkoutSessionView workout = TrackerPages.finita();

    private String page() {
        return pages.with(workout).open(workout.id()).page();
    }

    @Test
    @DisplayName("l'ordine: testata, il coach subito (Davide, 18/11), cosa hai fatto e la scheda corta, la nota, elimina in fondo")
    void itReadsInOrder() {
        String page = page();
        List<String> order = List.of("session-top", "ai-summary", ">Cosa hai fatto</h2>",
                "class=\"session-recap\"", ">La seduta</h2>", "session-note-done", "value=\"tracker\"");
        int last = -1;
        for (String mark : order) {
            int at = page.indexOf(mark);
            assertThat(at).as(mark + " c'e', dopo il precedente").isGreaterThan(last);
            last = at;
        }
        assertThat(page.split("value=\"tracker\"", -1).length - 1).as("un «Elimina» solo").isEqualTo(1);
    }

    @Test
    @DisplayName("tutti gli esercizi in fila, ognuno con le serie fatte e il suo totale")
    void everyExerciseWithItsTotal() {
        String page = page();
        String recap = TemplatePages.element(page, "class=\"session-recap\"");
        assertThat(recap.split("class=\"session-recap-row", -1).length - 1).as("quattro esercizi").isEqualTo(4);
        assertThat(recap).contains("2.000 kg").as("8 × 102,5, il 6 × 110 non spuntato no").contains("820 kg")
                .contains("180 kg");
        assertThat(page).doesNotContain("55 min<");
    }

    @Test
    @DisplayName("niente si scrive: nessuna scatola, nessun comando dell'esecuzione")
    void nothingIsWritable() {
        String page = page();
        assertThat(page).doesNotContain("class=\"session-box\"").doesNotContain("id=\"session-exercise-");
        assertThat(page).doesNotContain("name=\"conclude\"").doesNotContain("name=\"addSet\"")
                .doesNotContain("session-swap-open").doesNotContain("name=\"toggle\" value=\"\"");
    }
}
