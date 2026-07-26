package app.koraei.dto;

import java.util.List;

/**
 * One metric over the course of a workout, already thinned for display (spec §8.6).
 *
 * <p>Sent as two parallel arrays rather than a list of objects: for 1,200 points that roughly
 * halves the JSON, and it is the shape Chart.js consumes directly.
 *
 * @param metric   metric name, e.g. {@code hr}
 * @param unit     unit of the values, e.g. {@code bpm}
 * @param offsets  seconds elapsed since the start of the activity
 * @param values   the readings; a null entry means the device recorded nothing at that moment,
 *                 which Chart.js renders as a gap instead of a line through zero
 */
public record TelemetrySeries(String metric, String unit, List<Integer> offsets, List<Double> values) {
}
