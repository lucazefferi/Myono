package app.koraei.dto;

/**
 * What happened when a meal was logged: it worked, or it did not, and what the coach said about it.
 *
 * <p>Logging used to answer with a message key and nothing else — null for success, an i18n key for
 * every failure. That was the whole conversation the service could have with the page, which was
 * enough while the reply was four numbers. Davide asked for an opinion after every upload, and an
 * opinion has to travel from the estimate to the card somehow.
 *
 * <p>It is deliberately not stored. The sentence is about the plate that was just photographed and it
 * is read once, in the seconds after logging it; a column for it would mean a migration, a history of
 * opinions nobody revisits, and the same text redrawn under a meal from Tuesday. It rides back on the
 * request that created the entry and stops there.
 *
 * @param errorKey i18n key for why nothing was logged; null when the meal went in
 * @param advice   the coach's sentence about this meal; null when the entry was reused from a past
 *                 estimate, because no model was asked and there is no new opinion to give
 */
public record MealLogged(String errorKey, String advice) {

    public static MealLogged failed(String errorKey) {
        return new MealLogged(errorKey, null);
    }

    public static MealLogged of(String advice) {
        return new MealLogged(null, advice);
    }

    public boolean isLogged() {
        return errorKey == null;
    }

    public boolean hasAdvice() {
        return advice != null && !advice.isBlank();
    }
}
