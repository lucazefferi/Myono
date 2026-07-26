package app.koraei.dto;

import java.time.Instant;

/**
 * One message as the page shows it.
 *
 * @param fromCoach true for the coach's reply, false for the athlete's question
 * @param content   for a coach reply this is sanitised HTML rendered with {@code th:utext}; for an
 *                  athlete's question it is plain text, escaped by the template with {@code th:text}
 */
public record ChatMessageView(boolean fromCoach, String content, Instant createdAt) {
}
