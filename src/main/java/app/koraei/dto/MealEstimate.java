package app.koraei.dto;

import java.math.BigDecimal;

/**
 * What a meal was estimated to contain, before any of it reaches the database.
 *
 * <p>Failure is a value rather than an exception, the same choice {@link ChatReply},
 * {@link GymCoachReply} and {@link ScannedSchedule} make: an athlete photographing their lunch
 * should be told "I could not read that" and keep their day's log, not meet an error page
 * (spec §9.10).
 *
 * <p>Every macro is nullable and that is deliberate. "Two glasses of water" has hydration and
 * nothing else; a photograph may give kcal and fat and no honest number for the rest. Null means
 * "not known", which a zero would misreport as "none".
 *
 * @param description what the model understood it to be, shown on the row so the numbers are
 *                    reviewable — "620 kcal" is unreviewable, "150g pollo, 60g orzo" is not
 * @param messageKey  i18n key explaining why there is no estimate; null on success
 */
public record MealEstimate(String description, Integer kcal, BigDecimal carbsG, BigDecimal proteinG,
        BigDecimal fatG, Integer waterMl, String messageKey) {

    public static MealEstimate unavailable(String messageKey) {
        return new MealEstimate(null, null, null, null, null, null, messageKey);
    }

    /** True when the model answered and something usable came back. */
    public boolean isEstimated() {
        return messageKey == null && description != null && !isEmpty();
    }

    /** True when nothing at all was estimated — a row like this is not worth storing. */
    public boolean isEmpty() {
        return kcal == null && carbsG == null && proteinG == null && fatG == null && waterMl == null;
    }
}
