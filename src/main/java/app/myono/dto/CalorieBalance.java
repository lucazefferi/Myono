package app.myono.dto;

/**
 * What was eaten against the day's target, in one place: the card, the history and the coach read the same subtraction.
 *
 * <p><b>The target already holds the movement of an ordinary day</b> (the activity factor of the profile), so only what is
 * burned beyond it raises what can be eaten. Until 30/12 every active calorie was taken off what was eaten: the movement
 * counted twice, and a day with nothing eaten read «-65 of 2600, 2665 left» (Davide). «If I burn more I eat more» (Luca,
 * 20/10) still holds, past that point.
 *
 * @param intakeKcal eaten today
 * @param burnedKcal the active calories of the day: of the workouts, or of the whole day when a phone sums it
 * @param insideKcal the movement the target already holds ({@code RestingMetabolism.movementInTheTarget})
 */
public record CalorieBalance(int intakeKcal, int burnedKcal, int insideKcal) {

    /** What was burned beyond the movement the target holds: it is added to the target. */
    public int extraKcal() {
        return Math.max(0, burnedKcal - Math.max(0, insideKcal));
    }

    /** What can be eaten today, or null without a target. */
    public Integer allowedKcal(Integer targetKcal) {
        return targetKcal == null ? null : targetKcal + extraKcal();
    }

    /** The bar of the card: eaten over what can be eaten. Null without a target, and the card draws no bar. */
    public NutritionDay.Bar bar(Integer targetKcal) {
        return targetKcal == null ? null : NutritionDay.Bar.of(intakeKcal, allowedKcal(targetKcal));
    }

    /** How much is left to eat, or how far past it the day is. Null without a target. */
    public TargetGap gapTo(Integer targetKcal) {
        if (targetKcal == null) {
            return null;
        }
        int over = intakeKcal - allowedKcal(targetKcal);
        return new TargetGap(Math.abs(over), over > 0);
    }

    /**
     * @param kcal    never negative
     * @param surplus whether the day is past what can be eaten
     */
    public record TargetGap(int kcal, boolean surplus) {
    }

    /** Whether movement cost something today. */
    public boolean hasBurn() {
        return burnedKcal > 0;
    }
}
