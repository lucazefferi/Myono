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

    /**
     * The message as plain text, for somewhere that is not the thread.
     *
     * <p>A coach reply is stored as sanitised HTML because the thread renders it with
     * {@code th:utext} - paragraphs, lists, the occasional bold. The one-line preview on the
     * dashboard card wants the words and not the markup, and rendering that field with
     * {@code th:text} would show the tags to the athlete.
     *
     * <p>Tags are removed rather than escaped, and the result is rendered with {@code th:text}
     * wherever it is used, so this is a readability step and not the safety boundary - the
     * sanitising already happened, on the way in.
     */
    public String plainText() {
        if (content == null) {
            return "";
        }
        return content.replaceAll("<[^>]*>", " ")
                .replace("&nbsp;", " ")
                .replaceAll("\\s+", " ")
                .strip();
    }
}
