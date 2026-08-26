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
 * @param updatedAt  when its content or lifecycle state last changed
 * @param resolvedAt when it stopped being true, or null while it still is. The ordinary lifecycle
 *                   keeps the row so the athlete can review or reopen it; explicit deletion remains
 *                   a separate, tenant-scoped action
 * @param distance   how closely it matched the question that retrieved it; 0 when simply listed
 */
public record MemoryEntry(
        UUID id,
        String content,
        MemorySource source,
        Instant createdAt,
        Instant updatedAt,
        Instant resolvedAt,
        double distance) {

    /** Compatibility constructor for callers whose fixtures predate the update timestamp. */
    public MemoryEntry(
            UUID id,
            String content,
            MemorySource source,
            Instant createdAt,
            Instant resolvedAt,
            double distance) {
        this(id, content, source, createdAt, createdAt, resolvedAt, distance);
    }

    /** Still true, and therefore still binding on every recommendation. */
    public boolean isOpen() {
        return resolvedAt == null;
    }
}
