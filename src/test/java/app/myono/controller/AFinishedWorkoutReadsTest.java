package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.WorkoutSessionView;
import app.myono.view.TemplatePages;

/**
 * Una seduta finita si legge dall'alto: la testata ferma, «Cosa hai fatto» con le carte degli esercizi chiuse (dal
 * 21/10, al posto delle righe), la domanda sugli esercizi aggiunti, e la carta «La seduta» - la nota, il riepilogo del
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
    @DisplayName("l'ordine: testata, il coach subito (Davide, 18/11), cosa hai fatto e le carte, la nota, chiedi, elimina in fondo")
    void itReadsInOrder() {
        String page = page();
        List<String> order = List.of("session-top", "ai-summary", ">Cosa hai fatto</h2>",
                "id=\"session-exercise-", ">La seduta</h2>", "session-note-done", "session-ask", "value=\"tracker\"");
        int last = -1;
        for (String mark : order) {
            int at = page.indexOf(mark);
            assertThat(at).as(mark + " c'e', dopo il precedente").isGreaterThan(last);
            last = at;
        }
        assertThat(page.split("value=\"tracker\"", -1).length - 1).as("un «Elimina» solo").isEqualTo(1);
    }

    @Test
    @DisplayName("tutti gli esercizi, numerati come in esecuzione, ognuno con il suo totale")
    void everyExerciseWithItsTotal() {
        String page = page();
        // Il numero e' «Esercizio 1» sopra al nome dal 26/10, dove c'era il disco: la miniatura ne ha preso il posto.
        Matcher disc = Pattern.compile("<span class=\"exercise-order\" aria-hidden=\"true\">Esercizio ([^<]*)</span>")
                .matcher(page);
        List<String> numbers = new ArrayList<>();
        while (disc.find()) {
            numbers.add(disc.group(1).strip());
        }
        assertThat(numbers).containsExactly("1", "2", "3", "4");
        assertThat(page).contains("2.000 kg").as("8 × 102,5, il 6 × 110 non spuntato no").contains("820 kg")
                .contains("180 kg");
        assertThat(page).doesNotContain("55 min<");
    }

    @Test
    @DisplayName("niente si scrive: le scatole in sola lettura, nessun comando dell'esecuzione")
    void nothingIsWritable() {
        String page = page();
        Matcher box = Pattern.compile("<input class=\"session-box\"[^>]*>").matcher(page);
        int boxes = 0;
        while (box.find()) {
            boxes++;
            assertThat(box.group()).contains("readonly=\"readonly\"");
        }
        assertThat(boxes).as("tre scatole per serie, otto serie").isEqualTo(24);
        assertThat(page).doesNotContain("name=\"conclude\"").doesNotContain("name=\"addSet\"")
                .doesNotContain("session-swap-open").doesNotContain("name=\"toggle\" value=\"\"");
    }
}
