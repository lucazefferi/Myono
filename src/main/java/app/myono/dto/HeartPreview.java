package app.myono.dto;

import app.myono.util.Downsampler;
import app.myono.util.SmoothPath;

import java.util.ArrayList;
import java.util.List;

/**
 * The heart-rate line on a workout's block of the home (13/12, Luca: «il grafico del battito venga mostrato nella casella»,
 * like the silhouettes of a gym workout): the shape alone, drawn in a fixed box, a tap opens the charts.
 *
 * @param path the {@code d} of the curve inside {@link #WIDTH} by {@link #HEIGHT}
 */
public record HeartPreview(String path) {

    /** The drawing's box: the tile stretches it to its width. */
    public static final int WIDTH = 120;
    public static final int HEIGHT = 48;

    /** Enough points for the shape of a run, few enough for a tile. */
    static final int POINTS = 40;

    /** Room above and below the line, so its stroke is not cut at the box's edge. */
    private static final double PAD = 4;

    /** Fewer readings than this are not a line. */
    static final int FEWEST = 3;

    /** The drawing's box, for the {@code viewBox} of the tile's SVG. */
    public String viewBox() {
        return "0 0 " + WIDTH + " " + HEIGHT;
    }

    /**
     * The preview of one workout's readings, or null when they are too few to draw.
     *
     * @param offsets the seconds of each reading from the first, in order
     * @param bpm     the readings, one per offset
     */
    public static HeartPreview of(List<Integer> offsets, List<Double> bpm) {
        if (offsets == null || bpm == null || offsets.size() != bpm.size() || offsets.size() < FEWEST) {
            return null;
        }
        List<double[]> read = new ArrayList<>(offsets.size());
        for (int i = 0; i < offsets.size(); i++) {
            read.add(new double[] {offsets.get(i), bpm.get(i)});
        }
        List<double[]> kept = Downsampler.largestTriangleThreeBuckets(read, POINTS, p -> p[0], p -> p[1]);
        double first = kept.get(0)[0];
        double span = kept.get(kept.size() - 1)[0] - first;
        double low = kept.stream().mapToDouble(p -> p[1]).min().orElse(0);
        double high = kept.stream().mapToDouble(p -> p[1]).max().orElse(0);
        if (span <= 0) {
            return null;
        }
        double rise = Math.max(high - low, 1);
        List<SmoothPath.Point> points = new ArrayList<>(kept.size());
        for (double[] p : kept) {
            double x = (p[0] - first) / span * WIDTH;
            double y = PAD + (high - p[1]) / rise * (HEIGHT - 2 * PAD);
            points.add(new SmoothPath.Point(x, y));
        }
        String path = SmoothPath.through(points);
        return path.isEmpty() ? null : new HeartPreview(path);
    }
}
