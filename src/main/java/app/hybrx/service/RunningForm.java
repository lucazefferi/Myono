package app.hybrx.service;

import java.util.Locale;

/**
 * Stride length, in the units a runner actually uses, beside the cadence the coach reads.
 *
 * <p>The cadence itself - <b>the doubling</b>, 88 per leg is 176 steps a minute - is
 * {@link app.hybrx.dto.Cadence#stepsPerMinute}, because the workout page and its chart print the
 * same number and a conversion that lives in two places is a conversion that will be applied once
 * in one of them. It lived here until the page needed it (24/09).
 *
 * <p>Reported by Davide from the chat: he asked the coach to read his cadence and was told it had no
 * access to it. That was true and it was not a provider problem — the dashboard's comment on the last
 * session had been given cadence since the tibial-fasciitis work, and the chat's tools, which are a
 * different path to the same coach, still handed over date, sport, distance, duration, pace and heart
 * rate and nothing else. Two surfaces, one athlete, and only one of them could see the number.
 *
 * <p>Stride length is derived rather than stored, because it is arithmetic: distance over the number
 * of steps taken. No provider needs to supply it and no column has to hold it.
 */
final class RunningForm {

    private RunningForm() {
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
