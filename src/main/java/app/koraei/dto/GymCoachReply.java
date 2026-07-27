package app.koraei.dto;

/**
 * The outcome of asking the gym coach to comment on an exercise or a session.
 *
 * <p>Failure is a value here, not an exception, for the same reason as {@link ChatReply}: the gym
 * coach depends on the same external provider and the same budget limits, and when either refuses
 * the athlete should see a plain sentence rather than a broken page (spec §9.10).
 *
 * @param safeHtml   the comment, already sanitised (spec §7.8); empty when unavailable
 * @param messageKey i18n key explaining why there is no comment; null on success
 */
public record GymCoachReply(String safeHtml, String messageKey) {

    public static GymCoachReply answered(String safeHtml) {
        return new GymCoachReply(safeHtml, null);
    }

    public static GymCoachReply unavailable(String messageKey) {
        return new GymCoachReply("", messageKey);
    }

    public boolean isAnswered() {
        return messageKey == null;
    }
}
