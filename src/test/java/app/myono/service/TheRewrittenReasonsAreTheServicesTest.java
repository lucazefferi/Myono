package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.MemoryEntry;

/**
 * I perché di una nota riscritta in un'altra che la pagina legge ({@link MemoryEntry#REWRITTEN}) sono quelli che il servizio
 * scrive: due copie della stessa parola, tenute insieme (27/11, {@code ARewrittenNoteIsNotUntrueTest}).
 */
class TheRewrittenReasonsAreTheServicesTest {

    @Test
    @DisplayName("«superseded» e «split», come li scrive MemoryService, e non «pain_gone»")
    void theReasonsAreTheServicesOwn() {
        assertThat(MemoryEntry.REWRITTEN).isEqualTo(Set.of(MemoryService.SUPERSEDED, MemoryService.SPLIT))
                .doesNotContain(MemoryService.PAIN_GONE);
    }
}
