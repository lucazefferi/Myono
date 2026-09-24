package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;

import app.hybrx.dto.MemoryEntry;
import app.hybrx.model.MemorySource;

/** Security and lifecycle contract for permanent notes used by the conversational coach. */
class CoachMemoryLifecycleTest {

    @Test
    @DisplayName("a note says whether it is still true")
    void aNoteKnowsWhetherItStillHolds() {
        MemoryEntry live = note(UUID.randomUUID(), null);
        MemoryEntry closed = note(
                UUID.randomUUID(),
                Instant.parse("2026-05-01T09:00:00Z"));

        assertThat(live.isOpen()).as("nothing has ended it, so it still binds").isTrue();
        assertThat(closed.isOpen()).as("it has an end date, so it is history").isFalse();
        assertThat(closed.content()).isNotBlank();
    }

    /**
     * What the coach reads to decide whether to ask about an old problem: the age of every note a
     * search returns. (This file also held the tests of the tool that deleted notes; the tool is
     * gone - the notes are read-only to the model, scan S-100 - and the guarantee that none can be
     * deleted is the catalogue's own allowlist, {@code AiCoachToolCatalogBoundaryTest}.)
     */
    @Test
    @DisplayName("the memory search says how old each note is, and when it was last touched")
    void theSearchSaysHowOldEachNoteIs() {
        UUID athlete = UUID.randomUUID();
        UUID noteId = UUID.randomUUID();
        MemoryService memory = mock(MemoryService.class);
        AthleteClock clock = mock(AthleteClock.class);
        CoachTools tools = new CoachTools(null, null, memory, null, null, clock);
        when(memory.recall(athlete, "polpaccio")).thenReturn(List.of(note(noteId, null)));
        when(clock.zoneOf(athlete)).thenReturn(ZoneOffset.UTC);
        when(clock.today(athlete)).thenReturn(LocalDate.of(2026, 8, 26));

        Map<String, Object> search = tools.searchTrainingMemory("polpaccio",
                new ToolContext(Map.of(CoachTools.USER_ID_KEY, athlete)));

        assertThat(search.toString()).contains("ageDays=147", "updatedAgeDays=147");
    }

    private static MemoryEntry note(UUID id, Instant resolvedAt) {
        Instant created = Instant.parse("2026-04-01T09:00:00Z");
        return new MemoryEntry(
                id,
                "Fastidio ai polpacci in discesa",
                MemorySource.CHAT_NOTE,
                created,
                created,
                resolvedAt,
                0);
    }
}
