package app.hybrx.dto;

import java.time.Instant;
import java.util.UUID;

import app.hybrx.model.MemorySource;

/**
 * One thing the coach remembers about an athlete (RF-11).
 *
 * @param content    the memory itself, a single short sentence
 * @param source     how it came to be known
 * @param createdAt  when it started being true
 * @param updatedAt  when its content or lifecycle state last changed
 * @param resolvedAt when it stopped being true, or null while it still is. The ordinary lifecycle
 *                   keeps the row so the athlete can review or reopen it; explicit deletion remains
 *                   a separate, tenant-scoped action
 * @param hiddenAt   when the athlete said «non è così» about a habit, or null. A hidden habit stays
 *                   and stays current, and leaves every prompt (V129); always null for a note
 */
public record MemoryEntry(
        UUID id,
        String content,
        MemorySource source,
        Instant createdAt,
        Instant updatedAt,
        Instant resolvedAt,
        Instant hiddenAt) {

    /** A note or habit nobody hid: the shape every caller had before V129. */
    public MemoryEntry(UUID id, String content, MemorySource source, Instant createdAt,
            Instant updatedAt, Instant resolvedAt) {
        this(id, content, source, createdAt, updatedAt, resolvedAt, null);
    }

    /** Still true, and therefore still binding on every recommendation. */
    public boolean isOpen() {
        return resolvedAt == null;
    }

    /** Derived from the athlete's record by the night, with a key: «cosa il coach ha capito di te». */
    public boolean isHabit() {
        return source == MemorySource.INSIGHT;
    }

    /** A habit the athlete has set aside with «non è così». */
    public boolean isHidden() {
        return hiddenAt != null;
    }
}
