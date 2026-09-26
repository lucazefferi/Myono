package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.WorkoutSessionView;
import app.hybrx.view.TemplatePages;

/**
 * Una seduta finita si legge come la pagina 10 del mock (taglio 4b, 26/09), con le richieste scritte
 * che vincono: la testata ferma, «Cosa hai fatto», la domanda sugli esercizi aggiunti, e la carta «La
 * seduta» - la nota, il riepilogo del coach, «Chiedi al coach», e <b>«Elimina» in fondo</b>: quello che
 * distrugge sta in fondo, e prima il riepilogo stava sotto «Elimina».
 *
 * <p><b>Ogni serie esplicita</b> (<i>«4x8 non è vero… ogni serie deve essere esplicita anche se sono
 * uguali»</i>): quattro serie uguali sono quattro segni, mai «4 × 8». <b>Il numero del riepilogo è 1..N
 * di seguito</b> (D8, come il mock): un «1, 3» si legge come un difetto - dov'è il 2? I minuti accanto a
 * «Cosa hai fatto» se ne vanno: li dice la testata, una cosa detta una volta. E niente di Nuovo: il
 * volume e il confronto con la volta prima restano fuori (D9).
 */
class AFinishedWorkoutReadsTest {

    private final TrackerPages pages = new TrackerPages();
    private final WorkoutSessionView workout = TrackerPages.finita();

    private String page() {
        return pages.with(workout).open(workout.id()).page();
    }

    @Test
    @DisplayName("l'ordine: testata, cosa hai fatto, la domanda, la nota, il coach, chiedi, elimina in fondo")
    void itReadsInOrder() {
        String page = page();
        List<String> order = List.of("session-top", "session-recap", "session-adopt", ">La seduta</h2>",
                "session-note-done", "ai-summary", "session-ask", "value=\"tracker\"");
        int last = -1;
        for (String mark : order) {
            int at = page.indexOf(mark);
            assertThat(at).as(mark + " c'e', dopo il precedente").isGreaterThan(last);
            last = at;
        }
        assertThat(page.split("value=\"tracker\"", -1).length - 1).as("un «Elimina» solo").isEqualTo(1);
    }

    @Test
    @DisplayName("quattro serie uguali sono quattro segni, e la serie saltata non c'e'")
    void everySetIsSaid() {
        String recap = TemplatePages.element(page(), "class=\"card session-recap\"");
        List<String> chips = new ArrayList<>();
        Matcher chip = Pattern.compile("<li class=\"recap-set\">([^<]*)</li>").matcher(recap);
        while (chip.find()) {
            chips.add(chip.group(1).strip());
        }
        assertThat(chips).containsExactly("8 × 62,5 kg", "8 × 62,5 kg", "8 × 62,5 kg", "8 × 62,5 kg",
                "8 × 102,5 kg", "12 × 15 kg");
        assertThat(recap).doesNotContain("4 × 8").doesNotContain("6 × 110");
    }

    @Test
    @DisplayName("il numero del riepilogo va 1..N di seguito, anche con un esercizio non fatto in mezzo")
    void theNumbersFollowEachOther() {
        String recap = TemplatePages.element(page(), "class=\"card session-recap\"");
        Matcher disc = Pattern.compile("<span class=\"session-exercise-n\" aria-hidden=\"true\">([^<]*)</span>")
                .matcher(recap);
        List<String> numbers = new ArrayList<>();
        while (disc.find()) {
            numbers.add(disc.group(1).strip());
        }
        assertThat(numbers).containsExactly("1", "2", "3");
        assertThat(recap).contains("max 102,5 kg");
    }

    @Test
    @DisplayName("niente minuti accanto a «Cosa hai fatto», niente volume, nessun campo delle serie")
    void itSaysEachThingOnce() {
        String page = page();
        String recap = TemplatePages.element(page, "class=\"card session-recap\"");
        String heading = recap.substring(0, recap.indexOf("</h2>"));
        assertThat(heading).contains("Cosa hai fatto");
        assertThat(recap).doesNotContain("55 min").doesNotContainPattern("\\d+ min<");
        assertThat(page.toLowerCase()).doesNotContain("volume");
        assertThat(page).doesNotContain("session-box").doesNotContain("<textarea");
    }
}
