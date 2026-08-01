package app.koraei.dto;

/**
 * Today's energy expenditure, and how much of it was measured rather than worked out.
 *
 * <p>The second part is not a detail. This number appears next to what the athlete has eaten, so it
 * is read as permission — and the resting half of it is always an estimate from a formula, while the
 * training half is a real measurement only when something was actually measuring. Presenting the two
 * as one confident total is how a fitness app talks somebody into eating four hundred calories they
 * did not earn.
 *
 * @param restingKcal      resting metabolism for the day, or null when the profile lacks the inputs
 * @param trainedKcal      what today's workouts cost, summed since the athlete's local midnight
 * @param measured         whether any of the training figure came from a device rather than from
 *                         this application's own estimate
 * @param deviceConnected  whether a wearable or provider account is currently syncing
 * @param zoneId           the zone whose midnight this day resets on, for the page to name
 */
public record DailyEnergy(
        Integer restingKcal,
        int trainedKcal,
        boolean measured,
        boolean deviceConnected,
        String zoneId) {

    /** Base plus training, or null when there is no base to add to. */
    public Integer totalKcal() {
        return restingKcal == null ? null : restingKcal + trainedKcal;
    }

    /**
     * Whether the athlete should be told this is an approximation.
     *
     * <p>Shown when nothing measured today's training — either because no device is connected at
     * all, or because one is and it has not recorded anything with a calorie figure today. Both
     * cases mean the same thing for someone reading the number: it came from a formula.
     */
    public boolean isApproximate() {
        return !measured;
    }

    /** Whether to suggest connecting something, which is only useful when nothing is connected. */
    public boolean shouldSuggestConnecting() {
        return !deviceConnected;
    }
}
