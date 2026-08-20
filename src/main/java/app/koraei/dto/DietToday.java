package app.koraei.dto;

import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * What the athlete's plan says to eat today, and which meal is the next one.
 *
 * <p>Asked for by Davide: <i>"aggiungo un box sopra [il] piano alimentare che dice cosa devi mangiare
 * quel giorno, solo per chi carica piano alimentare"</i>.
 *
 * <p>A plan from a nutritionist is a day, not a week: the same meals repeat, and what somebody
 * actually wants at eleven in the morning is not the whole sheet but the next thing on it. So this is
 * the plan read against the clock — the meals in order, with the next one marked.
 *
 * <p><b>Only for a plan somebody uploaded.</b> The condition is not a detail: this box tells an
 * athlete what to eat, which is a thing only a professional's plan has any business doing. There is
 * no longer any other kind on file.
 *
 * <p>Nothing is invented. A meal with no time on it is left where the plan put it and never
 * highlighted, because a plan that did not say when is a plan that did not say when.
 */
public record DietToday(List<Meal> meals) {

    /** Nothing to show: no plan, or a plan with no meals in it. */
    public boolean isEmpty() {
        return meals == null || meals.isEmpty();
    }

    /**
     * One meal of the plan, as this box shows it.
     *
     * @param next whether this is the next one due today. False for every meal once the day's last
     *     one has passed — at eleven at night nothing is "next", and marking breakfast would be the
     *     box telling somebody to eat it now
     */
    public record Meal(String name, String at, String dishes, boolean next) {

        public boolean hasTime() {
            return at != null && !at.isBlank();
        }
    }

    /**
     * Reads the stored plan against the athlete's own clock.
     *
     * @param plan the plan on file, or null
     * @param now  the time where the athlete is, so a plan is read against their morning and not the
     *             server's
     */
    public static DietToday of(WrittenDiet plan, LocalTime now) {
        if (plan == null || !plan.exists()) {
            return new DietToday(List.of());
        }
        int nextIndex = nextIndexIn(plan, now);

        List<Meal> meals = new java.util.ArrayList<>();
        for (int i = 0; i < plan.meals().size(); i++) {
            WrittenDiet.Meal meal = plan.meals().get(i);
            meals.add(new Meal(meal.name(), meal.at(), dishesOf(meal), i == nextIndex));
        }
        return new DietToday(List.copyOf(meals));
    }

    /**
     * The first meal whose time has not passed, or -1 when the day's meals are all behind us.
     *
     * <p>By time rather than by position, because a plan is not always written in order and a badly
     * ordered sheet should not make the box point at the wrong meal. A meal with no time cannot be
     * next: there is nothing to compare.
     */
    private static int nextIndexIn(WrittenDiet plan, LocalTime now) {
        int nextIndex = -1;
        LocalTime soonest = null;
        for (int i = 0; i < plan.meals().size(); i++) {
            LocalTime at = timeOf(plan.meals().get(i).at());
            if (at == null || at.isBefore(now)) {
                continue;
            }
            if (soonest == null || at.isBefore(soonest)) {
                soonest = at;
                nextIndex = i;
            }
        }
        return nextIndex;
    }

    /** "08:00" as a time, or null for anything that is not one — a plan may say "a metà mattina". */
    private static LocalTime timeOf(String at) {
        if (at == null || at.isBlank()) {
            return null;
        }
        try {
            return LocalTime.parse(at.strip());
        } catch (DateTimeParseException notATime) {
            return null;
        }
    }

    /**
     * The dishes on one line, which is what a box above the plan can hold.
     *
     * <p>The plan itself is right underneath with a list per meal; repeating that layout here would
     * be the same card twice. One line answers "what am I eating at one o'clock" and sends anybody
     * who wants the grammages a few centimetres down the page.
     */
    private static String dishesOf(WrittenDiet.Meal meal) {
        if (meal.dishes() == null || meal.dishes().isEmpty()) {
            return "";
        }
        return meal.dishes().stream()
                .map(dish -> dish.hasAmount() ? dish.food() + " " + dish.amount() : dish.food())
                .filter(java.util.Objects::nonNull)
                .reduce((a, b) -> a + ", " + b)
                .orElse("");
    }
}
