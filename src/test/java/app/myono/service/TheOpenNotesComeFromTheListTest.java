package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.MemoryEntry;
import app.myono.model.MemorySource;

/**
 * Le note aperte prese dall'elenco completo che la Home ha già letto (30/11): la Home le leggeva due volte, una per le note in
 * fondo alla pagina e una per l'impronta dei riquadri, e con la lettura dei chilometri di corsa dell'Hyrox (25/11) la seconda
 * apertura contava 62 istruzioni su un tetto di 60 ({@code TheHomeCountsItsQueriesIT}). L'elenco completo ha le aperte in
 * testa, dalla più nuova, che è l'ordine di {@code AiMemoryRepository.findOpen}: l'impronta non cambia.
 */
class TheOpenNotesComeFromTheListTest {

    private static final Instant T = Instant.parse("2026-11-30T08:00:00Z");

    private static MemoryEntry note(String content, int hoursAgo, boolean resolved, boolean hidden) {
        Instant at = T.minusSeconds(hoursAgo * 3600L);
        return new MemoryEntry(UUID.randomUUID(), content, MemorySource.CHAT_NOTE, at, at, resolved ? T : null,
                hidden ? T : null, null, null);
    }

    @Test
    @DisplayName("dall'elenco completo restano le aperte e non nascoste, nell'ordine di prima")
    void theOpenOnesInTheirOrder() {
        MemoryEntry newest = note("ginocchio", 1, false, false);
        MemoryEntry hidden = note("abitudine nascosta", 2, false, true);
        MemoryEntry older = note("spalla", 3, false, false);
        MemoryEntry closed = note("caviglia passata", 4, true, false);

        assertThat(MemoryService.openOf(List.of(newest, hidden, older, closed))).containsExactly(newest, older);
        assertThat(MemoryService.openOf(null)).as("la pagina non le ha lette").isNull();
    }

    @Test
    @DisplayName("un elenco arrivato al tetto potrebbe non averle tutte: si rileggono")
    void aFullListIsReadAgain() {
        List<MemoryEntry> many = new ArrayList<>();
        for (int i = 0; i < 500; i++) {
            many.add(note("nota " + i, i, false, false));
        }
        assertThat(MemoryService.openOf(many)).isNull();
        assertThat(MemoryService.openOf(many.subList(0, 499))).hasSize(499);
    }
}
