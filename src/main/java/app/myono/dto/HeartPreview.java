package app.myono.dto;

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

    /** Enough slices for the shape of a workout, few enough for a smooth line in a tile (40 picked readings until 20/12). */
    public static final int POINTS = 30;

    /** Room above and below the line, so its stroke is not cut at the box's edge. */
    private static final double PAD = 4;

    /** Fewer readings than this are not a line. */
    static final int FEWEST = 3;

    /** The drawing's box, for the {@code viewBox} of the tile's SVG. */
    public String viewBox() {
        return "0 0 " + WIDTH + " " + HEIGHT;
    }

    /**
     * One of the {@link #POINTS} equal slices of a workout's time that has readings: how many, their mean second and their
     * mean rate. The database counts them ({@code TelemetryQueryRepository#heartSlicesOf}).
     */
    public record Slice(int readings, double seconds, double bpm) {
    }

    /**
     * The preview of one workout, or null when its readings are too few to draw. A point per slice (20/12, Luca: «il battito
     * è mostrato male»), and none for a slice without readings, so a gap is not filled. Until then forty readings were picked
     * to keep the peaks, and in a tile the line was a row of spikes.
     *
     * @param slices the slices with readings, in time order
     */
    public static HeartPreview of(List<Slice> slices) {
        if (slices == null || slices.stream().mapToInt(Slice::readings).sum() < FEWEST) {
            return null;
        }
        double first = slices.getFirst().seconds();
        double span = slices.getLast().seconds() - first;
        double low = slices.stream().mapToDouble(Slice::bpm).min().orElse(0);
        double high = slices.stream().mapToDouble(Slice::bpm).max().orElse(0);
        if (span <= 0) {
            return null;
        }
        double rise = Math.max(high - low, 1);
        List<SmoothPath.Point> points = new ArrayList<>(slices.size());
        for (Slice slice : slices) {
            double x = (slice.seconds() - first) / span * WIDTH;
            double y = PAD + (high - slice.bpm()) / rise * (HEIGHT - 2 * PAD);
            points.add(new SmoothPath.Point(x, y));
        }
        String path = SmoothPath.through(points);
        return path.isEmpty() ? null : new HeartPreview(path);
    }
}
