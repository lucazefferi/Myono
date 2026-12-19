package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.MemoryEntry;
import app.myono.model.MemorySource;

/**
 * La carta «Nuove note» della home mostra solo quello che e' ancora vero e non messo da parte:
 * un'abitudine nascosta con «Non e' cosi'» esce da ogni prompt, e la home - che e' un lettore anche
 * lei - la mostrava per una settimana (analisi del 03/10).
 */
class TheHomeShowsOnlyLiveNewNotesTest {

    @Test
    @DisplayName("una nota chiusa o un'abitudine messa da parte non sono «nuove note»; una aperta di ieri si'")
    void hiddenAndClosedAreNotNew() {
        Instant now = Instant.parse("2026-10-03T10:00:00Z");
        Instant yesterday = now.minusSeconds(86_400);
        MemoryEntry open = new MemoryEntry(UUID.randomUUID(), "Corre al mattino", MemorySource.INSIGHT,
                yesterday, yesterday, null, null);
        MemoryEntry hidden = new MemoryEntry(UUID.randomUUID(), "Salta la seconda palestra", MemorySource.INSIGHT,
                yesterday, yesterday, null, now);
        MemoryEntry closed = new MemoryEntry(UUID.randomUUID(), "Mal di ginocchio", MemorySource.SELF_REPORT,
                yesterday, yesterday, now, null);
        MemoryEntry old = new MemoryEntry(UUID.randomUUID(), "Celiaco", MemorySource.SELF_REPORT,
                now.minusSeconds(30L * 86_400), yesterday, null, null);

        assertThat(DashboardController.newNotesSince(List.of(open, hidden, closed, old), now.minusSeconds(7 * 86_400)))
                .containsExactly(open);
    }

    /** 19/12, Luca: «deve mostrare anteprima di quelle create da myono non i riassunti chat». */
    @Test
    @DisplayName("un riassunto della chat o una nota dell'atleta, anche di ieri, non sono «nuove osservazioni»")
    void onlyWhatMyonoWorkedOut() {
        Instant now = Instant.parse("2026-12-19T02:35:00Z");
        Instant yesterday = now.minusSeconds(86_400);
        MemoryEntry summary = new MemoryEntry(UUID.randomUUID(), "Avverti fastidio all'acromion destro",
                MemorySource.CHAT_SUMMARY, yesterday, yesterday, null, null);
        MemoryEntry said = new MemoryEntry(UUID.randomUUID(), "Ginocchio destro", MemorySource.SELF_REPORT,
                yesterday, yesterday, null, null);
        MemoryEntry habit = new MemoryEntry(UUID.randomUUID(), "Dormi poco", MemorySource.INSIGHT,
                now.minusSeconds(2 * 86_400), now.minusSeconds(2 * 86_400), null, null);

        assertThat(DashboardController.newNotesSince(List.of(summary, said, habit), now.minusSeconds(7 * 86_400)))
                .containsExactly(habit);
    }
}
