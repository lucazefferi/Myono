package app.hybrx.dto;

import java.time.Instant;
import java.util.List;

import app.hybrx.model.AppSection;

/**
 * One message as the page shows it.
 *
 * @param fromCoach true for the coach's reply, false for the athlete's question
 * @param content   for a coach reply this is sanitised HTML rendered with {@code th:utext}; for an
 *                  athlete's question it is plain text, escaped by the template with {@code th:text}
 * @param links     the sections the coach offered under this reply, empty on every other message.
 *                  Constants and not addresses: the path comes from {@link AppSection}, so nothing
 *                  the model wrote can end up as a destination on the page
 * @param lookedAt  what the coach looked at for this reply, written by the server and shown under it;
 *                  null on every message the model did not write
 * @param tokensUsed what the turn that wrote this reply cost in tokens, shown under it while
 *                  {@code app.ai.show-tokens} is on (04/10, for debugging); null on a question and on a
 *                  reply nothing was spent for
 */
public record ChatMessageView(boolean fromCoach, String content, Instant createdAt,
        List<AppSection> links, String lookedAt, Integer tokensUsed) {
}
