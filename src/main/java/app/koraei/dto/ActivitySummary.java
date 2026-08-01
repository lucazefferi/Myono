package app.koraei.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * One row of the activity list (RF-07).
 *
 * <p>A projection, not the entity: the list query selects only these columns, so a page of twenty
 * workouts never loads fields nobody is going to render. Values stay in their storage units and
 * are formatted by the view, keeping the same numbers available to the JSON API unchanged.
 *
 * @param distanceMeters   total distance, or {@code null} for sports that record none
 * @param paceSecondsPerKm average pace; null when there is no distance to divide by
 * @param trainingLoad     TRIMP score, null when the session had no heart-rate data
 */
public record ActivitySummary(
        UUID id,
        Instant startTime,
        String sportType,
        /**
         * What the athlete called this workout, or null.
         *
         * <p>Set for workouts performed in the application, where it is the name of the schedule
         * followed. An imported run is identified well enough by its sport and its date; four
         * "Strength training" rows in a week are not.
         */
        String title,
        Integer durationSeconds,
        Double distanceMeters,
        Double paceSecondsPerKm,
        Integer avgHeartRate,
        Integer maxHeartRate,
        Double trainingLoad,
        Integer calories,
        /**
         * Where the workout came from: {@code STRAVA} or {@code FIT_UPLOAD}.
         *
         * <p>On the last-session card this is the badge. "Synced" on its own would be a claim
         * without content — an athlete who uses both wants to know which of the two brought this
         * one in, because that is what tells them whether the connector is working.
         */
        String source,
        /**
         * The workout session behind this row, for the ones performed in the application.
         *
         * <p>Null for imports. It is what lets the history link an in-app workout to its tracker
         * page — the sets, the notes, the coach's analysis — rather than to the telemetry page,
         * which for a gym session has nothing on it.
         */
        UUID inAppSessionId) {

    /**
     * Which heart-rate zone the average sat in, 1 to 5, or null when it cannot be said.
     *
     * <p>Derived rather than stored: the zone depends on the athlete's maximum heart rate, which
     * they can correct on their profile at any time, and a number frozen at import would then
     * disagree with every other zone figure in the application.
     *
     * @param zoneBounds the lower bpm bound of each zone, ascending, from
     *                   {@code HeartRateZoneCalculator.zoneBounds} for the athlete's own maximum —
     *                   not this session's peak
     */
    public Integer zoneOf(int[] zoneBounds) {
        if (avgHeartRate == null || zoneBounds == null || zoneBounds.length == 0) {
            return null;
        }
        // Count the floors at or below the average. The first entry is the floor of zone 1, not
        // of zone 2 - starting the count at 1 and incrementing on it reported one zone too high,
        // which is a plausible-looking number and so the kind of wrong nobody notices by reading.
        int zone = 0;
        for (int bound : zoneBounds) {
            if (avgHeartRate >= bound) {
                zone++;
            }
        }
        // Below the floor of zone 1 is still recovery, so it reads as zone 1 rather than zero.
        return Math.max(1, Math.min(zone, zoneBounds.length));
    }

    /** "5:09" — minutes and seconds per kilometre, or null when the sport has no pace. */
    public String describePace() {
        if (paceSecondsPerKm == null || paceSecondsPerKm <= 0) {
            return null;
        }
        int total = (int) Math.round(paceSecondsPerKm);
        return total / 60 + ":" + String.format("%02d", total % 60);
    }
    /**
     * Whether this workout was tracked in the application rather than measured by a device.
     *
     * <p>Which decides whether its calorie figure is a measurement or ours. A gym session logged
     * here has no heart rate and no device behind it: the number comes from the MET equation in
     * {@link app.koraei.service.WorkoutEnergyEstimate}, and the card says so rather than printing
     * it beside figures that were measured.
     */
    public boolean isFromApp() {
        return app.koraei.model.Activity.SOURCE_IN_APP.equals(source);
    }

}
