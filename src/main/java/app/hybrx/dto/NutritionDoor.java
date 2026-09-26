package app.hybrx.dto;

/**
 * The home's door to the food of the day: the same figure as the head of {@code /diet}, and whether a
 * meal can be logged from it (taglio 6, 26/09).
 *
 * <p>The monitor left the home for «Alimentazione»; in its place, under the last session, a row says
 * what the head of that page says - the calories eaten, or the effective ones after a workout, against
 * the target - and its {@code +} opens the meal sheet right there. Built by
 * {@code NutritionCardModel} from the same {@link NutritionDay} and the same {@link CalorieBalance} as
 * the head, so the door and the page cannot say two numbers.
 *
 * @param net               a workout cost something today: the figure is the effective calories
 *                          (eaten minus burned), labelled as such, as on the page
 * @param figure            the number the head of {@code /diet} prints large
 * @param target            the calorie target, or null without a weight on the profile
 * @param estimateAvailable meals can be estimated here: the {@code +} is drawn
 */
public record NutritionDoor(boolean net, int figure, Integer target, boolean estimateAvailable) {

    /** The door for this day and this much training: the head of {@code /diet}, in one row. */
    public static NutritionDoor of(NutritionDay day, CalorieBalance balance, boolean estimateAvailable) {
        boolean net = balance.hasBurn();
        return new NutritionDoor(net, net ? balance.netKcal() : day.totalKcal(),
                day.targets().exist() ? day.targets().kcal() : null, estimateAvailable);
    }
}
