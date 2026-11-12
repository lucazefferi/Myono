package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.MemoryEntry;
import app.myono.model.MemorySource;

/**
 * Luca, 11/10, sui «Riassunti chat» dal 30/07 in giù: <i>«Le osservazioni AI devono essere in ordine cronologico, in alto
 * le più recenti in basso le più vecchie, paginazione a 10»</i>.
 */
class TheNotesAreNewestFirstTest {

    /** Dodici note, dalla più recente (la 1, del 12/10) alla più vecchia (la 12), come le legge il servizio. */
    private static List<MemoryEntry> twelve() {
        List<MemoryEntry> notes = new ArrayList<>();
        Instant newest = Instant.parse("2026-10-12T08:00:00Z");
        for (int n = 1; n <= 12; n++) {
            Instant at = newest.minus(n - 1, ChronoUnit.DAYS);
            notes.add(new MemoryEntry(UUID.randomUUID(), "Nota numero " + n + ".", MemorySource.CHAT_SUMMARY, at, at,
                    null));
        }
        return notes;
    }

    private static String summariesOf(CoachPages.Memory page, String... params) {
        String main = CoachPages.render(page.get(Map.of(), params));
        return TemplatePages.element(main, "class=\"memory-summaries\"");
    }

    @Test
    @DisplayName("la prima pagina: le dieci più recenti, la più nuova in alto, e «Più vecchi»")
    void theFirstPageIsTheNewestTen() {
        CoachPages.Memory page = new CoachPages.Memory();
        when(page.memory.listAll(CoachPages.ATHLETE)).thenReturn(twelve());

        String summaries = summariesOf(page);

        assertThat(summaries.indexOf("Nota numero 1.")).as("la più recente in alto").isPositive()
                .isLessThan(summaries.indexOf("Nota numero 2."));
        assertThat(summaries.indexOf("Nota numero 9.")).isLessThan(summaries.indexOf("Nota numero 10."));
        assertThat(summaries).doesNotContain("Nota numero 11.").doesNotContain("Nota numero 12.")
                .contains("12 note").contains("href=\"/memory?p=1#riassunti\"").contains("Più vecchi")
                .doesNotContain("Più recenti");
    }

    @Test
    @DisplayName("la seconda pagina: le due più vecchie, e «Più recenti»; le X ricordano la pagina")
    void theSecondPageIsTheOldest() {
        CoachPages.Memory page = new CoachPages.Memory();
        when(page.memory.listAll(CoachPages.ATHLETE)).thenReturn(twelve());

        String summaries = summariesOf(page, "p", "1");

        assertThat(summaries).contains("Nota numero 11.").contains("Nota numero 12.").doesNotContain("Nota numero 10.")
                .contains("href=\"/memory?p=0#riassunti\"").contains("Più recenti").doesNotContain("Più vecchi");
        assertThat(summaries).as("la X rimanda la pagina da cui parte").contains("name=\"p\" value=\"1\"");
    }

    @Test
    @DisplayName("una pagina che non c'è più è l'ultima, e un numero scritto male è la prima")
    void aPageOutOfRange() {
        CoachPages.Memory page = new CoachPages.Memory();
        when(page.memory.listAll(CoachPages.ATHLETE)).thenReturn(twelve());

        assertThat(summariesOf(page, "p", "7")).contains("Nota numero 12.").doesNotContain("Nota numero 1.<");
        assertThat(summariesOf(page, "p", "abc")).contains("Nota numero 1.").doesNotContain("Nota numero 11.");
    }

    @Test
    @DisplayName("dieci o meno: nessun pager")
    void tenFitOnePage() {
        CoachPages.Memory page = new CoachPages.Memory();
        when(page.memory.listAll(CoachPages.ATHLETE)).thenReturn(twelve().subList(0, 10));

        assertThat(summariesOf(page)).doesNotContain("history-pager");
    }

    /** «Modifica» su una nota della seconda pagina apre il foglio lì, e il salvataggio ci torna. */
    @Test
    @DisplayName("«Modifica» dalla seconda pagina: il foglio sulla seconda pagina, e il salva torna lì")
    void editingKeepsThePage() {
        CoachPages.Memory page = new CoachPages.Memory();
        List<MemoryEntry> notes = twelve();
        when(page.memory.listAll(CoachPages.ATHLETE)).thenReturn(notes);
        UUID eleventh = notes.get(10).id();

        String summaries = summariesOf(page, "p", "1");
        assertThat(summaries).contains("href=\"/memory?nota=" + eleventh + "&amp;p=1#nota-modifica\"");

        String main = CoachPages.render(page.get(Map.of(), "nota", eleventh.toString(), "p", "1"));
        assertThat(TemplatePages.element(main, "id=\"nota-modifica\"")).contains("name=\"p\" value=\"1\"")
                .contains("href=\"/memory?p=1\"");
        assertThat(page.post("/memory/" + eleventh, false, "content", "Corretta.", "p", "1").redirect())
                .isEqualTo("/memory?p=1#nota-" + eleventh);
    }
}
