package app.koraei.dto;

import java.time.Instant;
import java.util.List;

import app.koraei.model.AppSection;

/**
 * One message as the page shows it.
 *
 * @param fromCoach true for the coach's reply, false for the athlete's question
 * @param content   for a coach reply this is sanitised HTML rendered with {@code th:utext}; for an
 *                  athlete's question it is plain text, escaped by the template with {@code th:text}
 * @param links     the sections the coach offered under this reply, empty on every other message.
 *                  Constants and not addresses: the path comes from {@link AppSection}, so nothing
 *                  the model wrote can end up as a destination on the page
 */
public record ChatMessageView(boolean fromCoach, String content, Instant createdAt,
        List<AppSection> links) {
}
