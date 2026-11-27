package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.MemoryEntry;
import app.myono.model.MemorySource;

/**
 * Una nota riunita in un'altra, o divisa per argomento, non è una nota che non è più vera (27/11).
 *
 * <p>Segnalato così: <i>«note annullate ma rimaste altre con stessi dolori»</i>. Sulla pagina «Non più vere» c'erano «dolore
 * persistente nella parte posteriore della coscia sinistra», chiusa perché unita alla nota aperta del 24/11 sugli
 * ischiocrurali, e due volte la preferenza di alternare corsa e palestra, accanto alla nota aperta che dice la stessa cosa.
 * Barrate, con «Non è più vera» e «È tornato»: la stessa cosa vera e falsa sulla stessa pagina. Le riunite hanno una sezione
 * loro, che dice dove è finito quello che dicevano, e si ripristinano ancora.
 */
class ARewrittenNoteIsNotUntrueTest {

    private static final Instant SAID = Instant.parse("2026-11-20T08:00:00Z");
    private static final Instant CLOSED = Instant.parse("2026-11-24T09:00:00Z");

    @Test
    @DisplayName("una nota riunita o divisa sta in «Riunite in altre note», e «Non più vere» tiene solo quelle chiuse davvero")
    void aRewrittenNoteHasItsOwnSection() {
        UUID merged = UUID.randomUUID();
        UUID split = UUID.randomUUID();
        UUID gone = UUID.randomUUID();
        CoachPages.Memory page = new CoachPages.Memory();
        when(page.memory.listAll(CoachPages.ATHLETE)).thenReturn(List.of(
                new MemoryEntry(UUID.randomUUID(), "Riferisce dolore ricorrente agli ischiocrurali della coscia sinistra.",
                        MemorySource.SELF_REPORT, CLOSED, CLOSED, null),
                new MemoryEntry(merged, "Riferisce dolore persistente nella parte posteriore della coscia sinistra.",
                        MemorySource.SELF_REPORT, SAID, CLOSED, CLOSED, null, null, "superseded"),
                new MemoryEntry(split, "Ginocchio e polpaccio fanno male dopo la corsa.",
                        MemorySource.SELF_REPORT, SAID, CLOSED, CLOSED, null, null, "split"),
                new MemoryEntry(gone, "Riferisce dolore al polpaccio destro.",
                        MemorySource.SELF_REPORT, SAID, CLOSED, CLOSED, null, null, "pain_gone")));
        String list = TemplatePages.element(CoachPages.render(page.get(Map.of())), "id=\"memory-list\"");

        String untrue = TemplatePages.element(list, "class=\"memory-closed\"");
        assertThat(untrue).contains("Non più vere").contains("Riferisce dolore al polpaccio destro.")
                .contains("Non è più vera: chiusa il 24/11/2026.").contains("È tornato")
                .as("la nota riunita non è falsa: il suo contenuto è nella nota aperta")
                .doesNotContain("parte posteriore della coscia").doesNotContain("Ginocchio e polpaccio");

        String rewritten = TemplatePages.element(list, "class=\"memory-closed memory-rewritten\"");
        assertThat(rewritten).as("non barrata: non è falsa").doesNotContain("is-closed").contains("is-rewritten");
        assertThat(rewritten).contains("Riunite in altre note")
                .contains("parte posteriore della coscia").contains("Riunita il 24/11/2026")
                .contains("Ginocchio e polpaccio").contains("Divisa il 24/11/2026")
                .contains("Ripristina").contains("/memory/" + merged + "/reopen")
                .doesNotContain("Non è più vera").doesNotContain("È tornato");
    }

    @Test
    @DisplayName("senza note riunite, la sezione non c'è")
    void noSectionWithoutThem() {
        CoachPages.Memory page = new CoachPages.Memory();
        when(page.memory.listAll(CoachPages.ATHLETE)).thenReturn(List.of(
                new MemoryEntry(UUID.randomUUID(), "Riferisce dolore al polpaccio destro.",
                        MemorySource.SELF_REPORT, SAID, CLOSED, CLOSED, null, null, "pain_gone")));
        assertThat(CoachPages.render(page.get(Map.of()))).contains("Non più vere").doesNotContain("memory-rewritten");
    }
}
