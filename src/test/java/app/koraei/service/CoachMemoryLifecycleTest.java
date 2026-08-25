package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.koraei.dto.MemoryEntry;
import app.koraei.model.MemorySource;

/**
 * A note is allowed to end, and to change, and the difference between the two matters.
 *
 * <p>The application keeps lifecycle operations for explicit athlete/UI actions. The conversational
 * model is deliberately more restricted: {@link AiCoachToolCatalog} exposes append/search, but not
 * rewrite, close or delete. These tests pin the underlying lifecycle semantics and their tenant
 * boundaries; the separate catalogue boundary test pins what the model can actually invoke.
 */
class CoachMemoryLifecycleTest {

    @Test
    @DisplayName("a note says whether it is still true")
    void aNoteKnowsWhetherItStillHolds() {
        MemoryEntry live = note(null);
        MemoryEntry closed = note(Instant.parse("2026-05-01T09:00:00Z"));

        assertThat(live.isOpen()).as("nothing has ended it, so it still binds").isTrue();
        assertThat(closed.isOpen()).as("it has an end date, so it is history").isFalse();
        assertThat(closed.content())
                .as("closing keeps the note - the athlete's own record is not ours to erase")
                .isNotBlank();
    }

    /**
     * Lifecycle helpers remain bounded even though they are not registered in the AI catalogue.
     *
     * <p>The service scopes changes by the server-supplied athlete id and, for the chat-oriented
     * helper signatures, still requires current-message evidence as defence in depth. Neither path
     * deletes the note row.
     */
    @Test
    @DisplayName("internal note lifecycle helpers remain tenant scoped and non-destructive")
    void lifecycleHelpersRemainBounded() throws Exception {
        String tools = java.nio.file.Files.readString(
                java.nio.file.Path.of("src/main/java/app/koraei/service/CoachTools.java"));

        assertThat(tools).contains("closeAthleteNote", "updateAthleteNote");
        assertThat(tools).as("chat-oriented lifecycle helpers retain current-message grounding")
                .contains("isCurrentUserEvidence(note, context)")
                .contains("isCurrentUserEvidence(because, context)");
        assertThat(tools).as("closing is scoped by the athlete supplied by the server")
                .contains("memory.resolve(id, userId, because.strip())");
        assertThat(tools).as("rewriting is scoped by the athlete supplied by the server")
                .contains("memory.editNote(userId, id, note.strip())");
        assertThat(tools)
                .as("the lifecycle helper never deletes a note row")
                .doesNotContain("memory.forget(");
    }

    private static MemoryEntry note(Instant resolvedAt) {
        return new MemoryEntry(UUID.randomUUID(), "Fastidio ai polpacci in discesa",
                MemorySource.CHAT_NOTE, Instant.parse("2026-04-01T09:00:00Z"), resolvedAt, 0);
    }
}
