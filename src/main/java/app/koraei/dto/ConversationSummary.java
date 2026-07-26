package app.koraei.dto;

import java.time.Instant;
import java.util.UUID;

/** One entry in the list of past conversations. */
public record ConversationSummary(UUID id, String title, Instant createdAt) {
}
