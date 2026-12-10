package app.myono.dto;

/**
 * The reminder of the diet plan on the home's nutrition box: one meal, and when it is (Luca, 01/12, on the approved mock:
 * <i>«deve anche esserci il reminder di cosa è previsto da piano nutrizionale se presente»</i>, and the same evening, with the
 * box on his phone at 22:16 and no reminder: <i>«Manca anche il reminder dei pasti previsti da piano nutrizionale»</i>).
 *
 * <p>Until then the card showed only the meal marked «Adesso», and there is none after the day's last meal, nor on a plan whose
 * meals have no time: the card vanished exactly when the athlete opened the app in the evening. Now it always has a meal when
 * the plan has any: the next one today, or - with no time written - the one of now by the window of its name (breakfast from
 * midnight, a snack from 9, lunch from 12, an afternoon snack from 15, dinner from 19; {@link DietToday#windowOf}), or the
 * first of today when a name is not one of those, or after the last one the first of tomorrow - and with
 * nothing tomorrow today's last, so the day's plan still opens.
 *
 * <p>{@code day} is the plan of the day the meal belongs to: tapping the card opens the meal's dishes and then the list of
 * that day (Luca, 10/12).
 */
public record DietReminder(DietToday.Meal meal, When when, DietToday day) {

    /** Which day and which meal: the eyebrow of the card says it. */
    public enum When {
        /** The next meal today, by its time. */
        NEXT,
        /** Today's meals say no time: the one of now by the windows of their names, or the first one - «Oggi dal piano». */
        TODAY,
        /** Today's meals are behind: the first of tomorrow. */
        TOMORROW;

        /** The message key of the eyebrow. */
        public String eyebrow() {
            return "nutrition.plan." + name().toLowerCase(java.util.Locale.ROOT);
        }

        /** The message key of the line over the day's list: «Il tuo piano di oggi», or of tomorrow. */
        public String dayTitle() {
            return this == TOMORROW ? "nutrition.plan.day.tomorrow" : "nutrition.plan.day.today";
        }
    }

    /**
     * The reminder for the home, or null when the plan has no meal today nor tomorrow.
     *
     * @param today    the plan read against today's weekday and the athlete's clock
     * @param tomorrow the plan read against tomorrow's weekday, from midnight; asked only when today has nothing left
     */
    public static DietReminder of(DietToday today, java.util.function.Supplier<DietToday> tomorrow) {
        if (today != null && !today.isEmpty()) {
            DietToday.Meal next = today.next();
            if (next != null) {
                // Un piano senza orari, letto dalle fasce dei nomi: il pasto di adesso, «Oggi dal piano».
                return new DietReminder(next, today.byWindow() ? When.TODAY : When.NEXT, today);
            }
            if (today.untimed()) {
                return new DietReminder(today.meals().get(0), When.TODAY, today);
            }
        }
        DietToday after = tomorrow.get();
        if (after == null || after.isEmpty()) {
            return today == null || today.isEmpty() ? null : lastOf(today);
        }
        DietToday.Meal first = after.next() != null ? after.next() : after.meals().get(0);
        return new DietReminder(first, When.TOMORROW, after);
    }

    /** Today's last meal, past: with nothing tomorrow the day's plan still opens from the Home (review of 10/12). */
    private static DietReminder lastOf(DietToday today) {
        return new DietReminder(today.meals().get(today.meals().size() - 1), When.TODAY, today);
    }
}
