package app.koraei.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Tests for chart downsampling (spec §8.6).
 *
 * <p>The property that matters is not "fewer points" — dropping every tenth reading does that too.
 * It is that the points kept still tell the same story, which is what these assertions check.
 */
class DownsamplerTest {

    private record Point(double x, double y) {
    }

    private static List<Point> series(int size, java.util.function.IntToDoubleFunction shape) {
        List<Point> points = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            points.add(new Point(i, shape.applyAsDouble(i)));
        }
        return points;
    }

    private static List<Point> reduce(List<Point> points, int threshold) {
        return Downsampler.largestTriangleThreeBuckets(points, threshold, Point::x, Point::y);
    }

    @Test
    @DisplayName("returns at most the requested number of points")
    void respectsThreshold() {
        List<Point> reduced = reduce(series(5_000, i -> Math.sin(i / 100.0)), 500);

        assertThat(reduced).hasSize(500);
    }

    @Test
    @DisplayName("a series already short enough is returned unchanged")
    void leavesShortSeriesAlone() {
        List<Point> original = series(50, i -> i);

        assertThat(reduce(original, 1_200)).isEqualTo(original);
    }

    @Test
    @DisplayName("keeps the first and last reading")
    void preservesEndpoints() {
        List<Point> original = series(3_000, i -> i * 2.0);
        List<Point> reduced = reduce(original, 100);

        // Otherwise a chart would silently start late or stop early.
        assertThat(reduced.get(0)).isEqualTo(original.get(0));
        assertThat(reduced.get(reduced.size() - 1)).isEqualTo(original.get(original.size() - 1));
    }

    @Test
    @DisplayName("keeps a lone spike that fixed-interval sampling would lose")
    void preservesSpikes() {
        // The sprint at the end of an otherwise steady run: one sample out of 2,000. Keeping every
        // Nth point would drop it, and the athlete would see a flat line where the effort was.
        List<Point> original = new ArrayList<>(series(2_000, i -> 100.0));
        original.set(1_500, new Point(1_500, 190.0));

        List<Point> reduced = reduce(original, 200);

        assertThat(reduced).anyMatch(point -> point.y() == 190.0);
    }

    @Test
    @DisplayName("keeps both a peak and a trough")
    void preservesShape() {
        List<Point> original = new ArrayList<>(series(1_000, i -> 140.0));
        original.set(300, new Point(300, 60.0));   // a pause
        original.set(700, new Point(700, 185.0));  // a hard effort

        List<Point> reduced = reduce(original, 120);

        assertThat(reduced).anyMatch(p -> p.y() == 60.0);
        assertThat(reduced).anyMatch(p -> p.y() == 185.0);
    }

    @Test
    @DisplayName("chronological order survives")
    void keepsOrder() {
        List<Point> reduced = reduce(series(4_000, i -> Math.random() * 100), 300);

        assertThat(reduced).isSortedAccordingTo((a, b) -> Double.compare(a.x(), b.x()));
    }

    @Test
    @DisplayName("degenerate thresholds do not throw")
    void handlesTinyThresholds() {
        // A caller asking for 2 points has asked for something the algorithm cannot express;
        // returning the original beats throwing in the middle of rendering a page.
        assertThat(reduce(series(100, i -> i), 2)).hasSize(100);
        assertThat(reduce(List.of(), 100)).isEmpty();
    }
}
