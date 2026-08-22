package app.koraei.dto;

import java.time.Instant;
import java.util.UUID;

import app.koraei.model.MemorySource;

/**
 * One thing the coach remembers about an athlete (RF-11).
 *
 * @param content    the memory itself, a single short sentence
 * @param source     how it came to be known
 * @param createdAt  when it started being true
 * @param resolvedAt when it stopped being true, or null while it still is. A niggle that has passed
 *                   is not a note to delete: it is a note with an end. The row stays - the athlete
 *                   can see it in their notes and can reopen it by saying the problem is back - and
 *                   only the coach's prompt stops carrying it as a live constraint
 * @param distance   how closely it matched the question that retrieved it; 0 when simply listed
 */
public record MemoryEntry(UUID id, String content, MemorySource source, Instant createdAt,
        Instant resolvedAt, double distance) {

    /** Still true, and therefore still binding on every recommendation. */
    public boolean isOpen() {
        return resolvedAt == null;
    }
}
