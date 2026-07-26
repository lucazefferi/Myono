package app.koraei.dto;

import java.time.Instant;
import java.util.UUID;

import app.koraei.model.MemorySource;

/**
 * One thing the coach remembers about an athlete (RF-11).
 *
 * @param content  the memory itself, a single short sentence
 * @param source   how it came to be known
 * @param distance how closely it matched the question that retrieved it; 0 when simply listed
 */
public record MemoryEntry(UUID id, String content, MemorySource source, Instant createdAt, double distance) {
}
