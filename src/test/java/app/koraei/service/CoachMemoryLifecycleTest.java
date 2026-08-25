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
 * <p>Until now the coach's memory could only grow. A calf niggle written in March was still a live
 * constraint in May, and the advice went on working around calves that had been fine for weeks —
 * reported exactly that way: <i>"ha in nota che soffro i polpacci, dovrebbe chiedermi come va il
 * dolore e in base alla risposta eliminare la nota precedente se è passato o crearne di nuove"</i>.
 *
 * <p>Three outcomes, and picking the wrong one is its own bug. <b>Ended</b> closes the note: it stays
 * on the athlete's page, dated, and stops binding recommendations. <b>Changed</b> rewrites it — "ha
 * una lussazione alla spalla" becomes "è guarito da poco da una lussazione", which is a different
 * instruction to a coach and the right one; closing it instead would train that shoulder as though
 * it had never been hurt. <b>New</b> writes another note.
 *
 * <p>What is pinned here is the part that is not the model's judgement: that closing keeps the row
 * rather than destroying it, that a note answers whether it is still true, that both writes are
 * scoped to the athlete who owns them, and that the model cannot mutate memory from historical
 * context alone — the current athlete message must contain the evidence for the change.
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
     * The rules that make the tools safe, read off the source rather than trusted.
     *
     * <p>Closing and rewriting are intentionally possible, but they are bounded twice: the service
     * scopes the write by the server-supplied athlete id, and the proposed text/reason must be
     * grounded in the current athlete message. Neither operation deletes a note.
     */
    @Test
    @DisplayName("the coach can close and rewrite a note only from current-message evidence")
    void theToolsAreBoundedAsDocumented() throws Exception {
        String tools = java.nio.file.Files.readString(
                java.nio.file.Path.of("src/main/java/app/koraei/service/CoachTools.java"));

        assertThat(tools).as("closing exists and is what an ended complaint gets")
                .contains("closeAthleteNote");
        assertThat(tools).as("rewriting exists and is what a changed one gets")
                .contains("updateAthleteNote");
        assertThat(tools).as("mutations must be grounded in the current athlete message")
                .contains("isCurrentUserEvidence(note, context)")
                .contains("isCurrentUserEvidence(because, context)");
        assertThat(tools).as("closing goes through the service, which scopes by athlete")
                .contains("memory.resolve(id, userId, because.strip())");
        assertThat(tools).as("rewriting does too")
                .contains("memory.editNote(userId, id, note.strip())");
        assertThat(tools)
                .as("no tool may delete a note: that stays the athlete's own act, on their page")
                .doesNotContain("memory.forget(");
    }

    private static MemoryEntry note(Instant resolvedAt) {
        return new MemoryEntry(UUID.randomUUID(), "Fastidio ai polpacci in discesa",
                MemorySource.CHAT_NOTE, Instant.parse("2026-04-01T09:00:00Z"), resolvedAt, 0);
    }
}
