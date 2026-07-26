package app.koraei.dto;

import java.util.UUID;

/**
 * The outcome of asking the coach a question.
 *
 * <p>Failure is a value here, not an exception. The chat is the one feature that depends on an
 * outside provider, and when that provider is slow, down or over budget the athlete should see a
 * sentence explaining it — not an error page that suggests the whole application broke
 * (spec §9.10).
 *
 * @param conversationId the thread this belongs to; null when nothing was answered
 * @param safeHtml       the reply, already converted from Markdown and sanitised (spec §7.8);
 *                       empty when unavailable
 * @param messageKey     i18n key explaining why there is no answer; null on success
 */
public record ChatReply(UUID conversationId, String safeHtml, String messageKey) {

    public static ChatReply answered(UUID conversationId, String safeHtml) {
        return new ChatReply(conversationId, safeHtml, null);
    }

    /** No answer, for a reason the athlete can understand and usually act on. */
    public static ChatReply unavailable(String messageKey) {
        return new ChatReply(null, "", messageKey);
    }

    public boolean isAnswered() {
        return messageKey == null;
    }
}
