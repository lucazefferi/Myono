package app.hybrx.dto;

import java.math.BigDecimal;

/**
 * What a meal was estimated to contain, before any of it reaches the database.
 *
 * <p>Failure is a value rather than an exception, the same choice {@link ChatReply},
 * {@link GymCoachReply} and {@link ScannedSchedule} make: an athlete photographing their lunch
 * should be told "I could not read that" and keep their day's log, not meet an error page
 * (spec §9.10).
 *
 * <p>Every macro is nullable and that is deliberate. A plate photographed from above has
 * nothing else; a photograph may give kcal and fat and no honest number for the rest. Null means
 * "not known", which a zero would misreport as "none".
 *
 * @param description what the model understood it to be, shown on the row so the numbers are
 *                    reviewable — "620 kcal" is unreviewable, "150g pollo, 60g orzo" is not
 * @param advice      one sentence on the meal itself, shown once after it is logged and not stored.
 *                    Davide asked for an opinion after every upload: a plate photographed and
 *                    answered with four numbers is a receipt, and nobody photographs their lunch to
 *                    be given a receipt. It rides back on the same completion as the figures, so it
 *                    costs nothing extra — which is also why it is null whenever the entry came from
 *                    a past estimate instead of the model.
 * @param messageKey  i18n key explaining why there is no estimate; null on success
 */
public record MealEstimate(String description, Integer kcal, BigDecimal carbsG, BigDecimal proteinG,
        BigDecimal fatG, String advice, String messageKey) {

    /**
     * What a plausible meal may contain, past which a figure is a misread rather than a meal.
     *
     * <p>Here rather than in the service that estimates, because they are facts about these numbers
     * rather than about one caller. There is one way in again — the correction form used to be a
     * second, taking figures typed by hand, and had to be held to the same ceilings so that what the
     * estimator threw away could not be typed in instead. Now a correction changes the words and the
     * figures are estimated from them, so everything that reaches these columns has come through
     * here.
     */
    public static final int MAX_KCAL = 10_000;
    public static final BigDecimal MAX_MACRO_G = new BigDecimal("2000");

    /** As long as the column, so a description is cut rather than failing an insert. */
    public static final int MAX_DESCRIPTION = TextLimits.MEAL_TEXT;

    /** As long as one spoken sentence; a paragraph under a meal row is a paragraph nobody reads. */
    public static final int MAX_ADVICE = 300;

    public static MealEstimate unavailable(String messageKey) {
        return new MealEstimate(null, null, null, null, null, null, messageKey);
    }

    /** The same figures without the advice, for an advice the checks withheld. */
    public MealEstimate withoutAdvice() {
        return new MealEstimate(description, kcal, carbsG, proteinG, fatG, null, messageKey);
    }

    /** True when the model had something to say about the meal beyond counting it. */
    public boolean hasAdvice() {
        return advice != null && !advice.isBlank();
    }

    /** True when the model answered and something usable came back. */
    public boolean isEstimated() {
        return messageKey == null && description != null && !isEmpty();
    }

    /** True when nothing at all was estimated — a row like this is not worth storing. */
    public boolean isEmpty() {
        return kcal == null && carbsG == null && proteinG == null && fatG == null;
    }
}
