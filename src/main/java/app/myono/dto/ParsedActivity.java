package app.myono.dto;

import java.time.Instant;
import java.util.List;

/**
 * A workout decoded from a {@code .FIT} file, in our own vocabulary rather than Garmin's.
 *
 * <p>This record is the boundary between the SDK and the rest of the application: everything past
 * this point works with these types, so swapping the decoder later means rewriting one class.
 *
 * <p>Every metric is nullable. A FIT file contains whatever the device recorded — a basic watch has
 * no power meter, a treadmill run has no altitude — and a missing field is normal data, not an
 * error.
 *
 * @param startTime       when the workout started (UTC)
 * @param sportType       our sport code, e.g. {@code RUNNING}
 * @param durationSeconds total elapsed time
 * @param movingSeconds   time excluding pauses
 * @param distanceMeters  total distance
 * @param avgHeartRate    average heart rate in bpm
 * @param maxHeartRate    peak heart rate in bpm
 * @param avgPowerWatts   average power
 * @param maxPowerWatts   peak power
 * @param avgCadence      average cadence
 * @param elevationGainM  total ascent
 * @param calories        energy expenditure as reported by the device
 * @param samples         the per-second telemetry; may be empty for a summary-only file
 * @param laps            the laps the watch marked, by hand or every kilometre, in order; may be
 *                        empty
 * @param runningForm     the session's running dynamics (14/10), {@link RunningForm#NONE} without them
 */
public record ParsedActivity(
        Instant startTime,
        String sportType,
        Integer durationSeconds,
        Integer movingSeconds,
        Double distanceMeters,
        Integer avgHeartRate,
        Integer maxHeartRate,
        Integer avgPowerWatts,
        Integer maxPowerWatts,
        Integer avgCadence,
        Double elevationGainM,
        Integer calories,
        List<ParsedSample> samples,
        List<ActivityLap> laps,
        RunningForm runningForm) {

    public ParsedActivity {
        runningForm = runningForm == null ? RunningForm.NONE : runningForm;
        laps = laps == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(laps));
        samples = samples == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(samples));
    }

    /**
     * Average pace derived from distance and moving time, in seconds per kilometre.
     *
     * <p>Computed here rather than read from the file because not every device reports it, and a
     * value we derive the same way every time is comparable across devices.
     *
     * @return seconds per km, or {@code null} when distance or time is missing or zero
     */
    public Double avgPaceSecondsPerKm() {
        Integer seconds = movingSeconds != null ? movingSeconds : durationSeconds;
        if (seconds == null || seconds <= 0 || distanceMeters == null || distanceMeters <= 0) {
            return null;
        }
        return seconds / (distanceMeters / 1000.0);
    }
}
