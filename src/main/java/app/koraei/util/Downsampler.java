package app.koraei.util;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToDoubleFunction;

/**
 * Reduces a long series of measurements to a few points that still look the same on a chart.
 *
 * <p>A one-hour run records ~3,600 readings per metric. Sending them all to the browser means a
 * payload measured in megabytes and a canvas that stutters on a phone, to draw a line maybe 800
 * pixels wide. So the series is thinned server-side (spec §8.6).
 *
 * <p>The obvious approach — keep every tenth point — is the wrong one: it drops exactly the sprint
 * or the moment the athlete faded, because those are single spikes. This uses
 * <b>Largest-Triangle-Three-Buckets</b> instead, which picks from each bucket the point that
 * contributes most to the visible shape of the curve. Peaks and drops survive; flat stretches
 * collapse.
 *
 * <p>Pure functions with no dependencies, so the behaviour is covered by fast unit tests.
 */
public final class Downsampler {

    private Downsampler() {
    }

    /**
     * Thins {@code points} down to at most {@code threshold} entries.
     *
     * @param points    the full series, in chronological order
     * @param threshold maximum points to return; must be at least 3 for the algorithm to have
     *                  anything to choose between
     * @param xOf       reads the horizontal value (time) of a point
     * @param yOf       reads the vertical value (the metric) of a point
     * @return a new list; the original is never modified. The first and last points are always
     *     kept, so the chart still starts and ends where the workout did
     */
    public static <T> List<T> largestTriangleThreeBuckets(
            List<T> points, int threshold, ToDoubleFunction<T> xOf, ToDoubleFunction<T> yOf) {

        int size = points.size();
        if (threshold >= size || threshold < 3) {
            return List.copyOf(points);
        }

        List<T> sampled = new ArrayList<>(threshold);
        // Every bucket but the first and last holds this many points.
        double bucketSize = (double) (size - 2) / (threshold - 2);

        sampled.add(points.get(0));
        int previousIndex = 0;

        for (int i = 0; i < threshold - 2; i++) {
            // Average of the *next* bucket: the third corner of every triangle we measure.
            int nextStart = (int) Math.floor((i + 1) * bucketSize) + 1;
            int nextEnd = Math.min((int) Math.floor((i + 2) * bucketSize) + 1, size);
            double avgX = 0;
            double avgY = 0;
            int count = nextEnd - nextStart;
            for (int j = nextStart; j < nextEnd; j++) {
                avgX += xOf.applyAsDouble(points.get(j));
                avgY += yOf.applyAsDouble(points.get(j));
            }
            if (count > 0) {
                avgX /= count;
                avgY /= count;
            }

            // Within the current bucket, keep the point forming the largest triangle with the
            // previously kept point and that average - i.e. the one that bends the line the most.
            int rangeStart = (int) Math.floor(i * bucketSize) + 1;
            int rangeEnd = (int) Math.floor((i + 1) * bucketSize) + 1;
            double previousX = xOf.applyAsDouble(points.get(previousIndex));
            double previousY = yOf.applyAsDouble(points.get(previousIndex));

            double largestArea = -1;
            int chosen = rangeStart;
            for (int j = rangeStart; j < Math.min(rangeEnd, size); j++) {
                double area = Math.abs(
                        (previousX - avgX) * (yOf.applyAsDouble(points.get(j)) - previousY)
                                - (previousX - xOf.applyAsDouble(points.get(j))) * (avgY - previousY)) / 2.0;
                if (area > largestArea) {
                    largestArea = area;
                    chosen = j;
                }
            }

            sampled.add(points.get(chosen));
            previousIndex = chosen;
        }

        sampled.add(points.get(size - 1));
        return sampled;
    }
}
