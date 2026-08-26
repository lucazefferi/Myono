package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;

import app.koraei.dto.MemoryEntry;
import app.koraei.model.MemorySource;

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

    @Test
    @DisplayName("deletion requires current-message resolution and a same-turn search result")
    void deletionRequiresBothIndependentProofs() {
        UUID athlete = UUID.randomUUID();
        UUID noteId = UUID.randomUUID();
        MemoryService memory = mock(MemoryService.class);
        AthleteClock clock = mock(AthleteClock.class);
        CoachTools tools = new CoachTools(null, null, memory, null, null, clock);
        Set<UUID> searchedIds = new HashSet<>();
        String message = "Sì, il problema al polpaccio è risolto.";
        ToolContext context = context(athlete, message, searchedIds);

        Map<String, Object> beforeSearch = tools.deleteUserNote(
                noteId.toString(), "il problema al polpaccio è risolto", context);
        assertThat(beforeSearch.get("deleted")).isEqualTo(false);
        verify(memory, never()).forget(noteId, athlete);

        when(memory.recall(athlete, "polpaccio")).thenReturn(List.of(note(noteId, null)));
        when(clock.zoneOf(athlete)).thenReturn(ZoneOffset.UTC);
        when(clock.today(athlete)).thenReturn(LocalDate.of(2026, 8, 26));
        when(memory.forget(noteId, athlete)).thenReturn(true);

        Map<String, Object> search = tools.searchTrainingMemory("polpaccio", context);
        Map<String, Object> afterSearch = tools.deleteUserNote(
                noteId.toString(), "il problema al polpaccio è risolto", context);

        assertThat(searchedIds).containsExactly(noteId);
        assertThat(search.toString()).contains("ageDays", "updatedAgeDays");
        assertThat(afterSearch.get("deleted")).isEqualTo(true);
        verify(memory).forget(noteId, athlete);
    }

    @Test
    @DisplayName("a model cannot extract a positive word from a negated athlete message")
    void negatedResolutionFailsClosed() {
        UUID athlete = UUID.randomUUID();
        UUID noteId = UUID.randomUUID();
        MemoryService memory = mock(MemoryService.class);
        CoachTools tools = new CoachTools(null, null, memory, null, null, null);
        ToolContext context = context(
                athlete,
                "No, non è ancora risolto.",
                new HashSet<>(Set.of(noteId)));

        Map<String, Object> result = tools.deleteUserNote(
                noteId.toString(), "risolto", context);

        assertThat(result.get("deleted")).isEqualTo(false);
        verify(memory, never()).forget(noteId, athlete);
    }

    @Test
    @DisplayName("a contradictory current message also fails closed")
    void laterPainOverridesAnEarlierResolutionWord() {
        UUID athlete = UUID.randomUUID();
        UUID noteId = UUID.randomUUID();
        MemoryService memory = mock(MemoryService.class);
        CoachTools tools = new CoachTools(null, null, memory, null, null, null);
        ToolContext context = context(
                athlete,
                "Era risolto, ma ora mi fa male.",
                new HashSet<>(Set.of(noteId)));

        Map<String, Object> result = tools.deleteUserNote(
                noteId.toString(), "risolto", context);

        assertThat(result.get("deleted")).isEqualTo(false);
        verify(memory, never()).forget(noteId, athlete);
    }

    private static ToolContext context(
            UUID athlete,
            String currentMessage,
            Set<UUID> searchedIds) {
        return new ToolContext(Map.of(
                CoachTools.USER_ID_KEY, athlete,
                CoachTools.USER_MESSAGE_KEY, currentMessage,
                CoachTools.SEARCHED_MEMORY_IDS_KEY, searchedIds));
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
