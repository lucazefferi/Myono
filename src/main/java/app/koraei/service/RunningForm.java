package app.koraei.service;

import java.util.Locale;

/**
 * Cadence and stride length, in the units a runner actually uses.
 *
 * <p>Its own class for one reason, and it is the reason every shared prompt block in this package
 * has one: <b>the doubling</b>. Strava reports running cadence per leg, and so does a Garmin FIT
 * session record — a runner turning over at 176 steps a minute is stored as 88. Handing 88 to a
 * coach that knows 170–180 is the range to aim for produces confident, precise, exactly wrong advice
 * ("your cadence is very low") to somebody who is already where they should be. A conversion that
 * lives in two places is a conversion that will be applied once in one of them.
 *
 * <p>Reported by Davide from the chat: he asked the coach to read his cadence and was told it had no
 * access to it. That was true and it was not a provider problem — the dashboard's comment on the last
 * session had been given cadence since the tibial-fasciitis work, and the chat's tools, which are a
 * different path to the same coach, still handed over date, sport, distance, duration, pace and heart
 * rate and nothing else. Two surfaces, one athlete, and only one of them could see the number.
 *
 * <p>Stride length is derived rather than stored, because it is arithmetic: distance over the number
 * of steps taken. No provider needs to supply it and no column has to hold it.
 *
 * <p>Cycling cadence is per-crank and already what it appears to be, which is why the doubling is
 * asked for explicitly by the caller rather than guessed here.
 */
final class RunningForm {

    private RunningForm() {
    }

    /**
     * Cadence as steps per minute, counting both feet.
     *
     * @param avgCadence what the device stored, per leg for running
     * @return the figure a runner would recognise, or null when there is nothing to convert
     */
    static Integer stepsPerMinute(Integer avgCadence) {
        if (avgCadence == null || avgCadence <= 0) {
            return null;
        }
        return avgCadence * 2;
    }

    /**
     * Metres covered per step.
     *
     * @return the stride, or null when any of the three figures it needs is missing — a stride
     *     computed from a distance nobody recorded is a number invented for a prompt
     */
    static Double strideMetres(Integer stepsPerMinute, Double distanceMetres, Integer durationSeconds) {
        if (stepsPerMinute == null || distanceMetres == null || distanceMetres <= 0
                || durationSeconds == null || durationSeconds <= 0) {
            return null;
        }
        double steps = stepsPerMinute * (durationSeconds / 60.0);
        return steps > 0 ? distanceMetres / steps : null;
    }

    /** The stride to two decimals, which is as precise as the figure honestly is. */
    static String strideLabel(double strideMetres) {
        return String.format(Locale.ROOT, "%.2f", strideMetres);
    }
}
