package app.myono.service;

import app.myono.repository.TelemetryQueryRepository.Sample;
import java.util.ArrayList;
import java.util.List;

/**
 * The slope of a workout, second by second, from its height and its distance (13/12, Luca: «la pendenza»). No phone
 * store and no file keeps a slope, and the coordinates never reach the server: the height over the distance covered
 * is all there is, and all it takes.
 *
 * <p>Over a stretch of {@link #STRETCH_M} metres centred on each reading, because a barometer moves by a metre
 * standing still and over two metres that would be a 50% climb. Where the distance is missing it is the speed run
 * forward; where the height is missing, the athlete is standing, the stretch is too short, or the result is no road
 * a foot or a wheel takes, the reading is a gap.
 */
public final class Grade {

    /** The stretch each slope is measured over, half before the reading and half after. */
    static final double STRETCH_M = 50;
    /** A stretch shorter than this, at the start, the end or standing, says nothing. */
    static final double SHORTEST_M = 20;
    /** Steeper than this is a sensor, not a hill. */
    static final double STEEPEST_PCT = 45;

    private Grade() {
    }

    /**
     * The slope at every reading, in percent to one decimal; the three lists are the same rows of the same workout.
     */
    public static List<Sample> of(List<Sample> altitude, List<Sample> distance, List<Sample> speed) {
        int n = altitude.size();
        double[] metres = covered(distance, speed);
        List<Sample> grades = new ArrayList<>(n);
        int lo = 0;
        int hi = 0;
        for (int i = 0; i < n; i++) {
            Double height = altitude.get(i).value();
            boolean standing = i > 0 && metres[i] == metres[i - 1];
            if (height == null || Double.isNaN(metres[i]) || standing) {
                grades.add(new Sample(altitude.get(i).offsetSeconds(), null));
                continue;
            }
            while (lo < i && (Double.isNaN(metres[lo]) || metres[lo] < metres[i] - STRETCH_M / 2)) {
                lo++;
            }
            hi = Math.max(hi, i);
            while (hi + 1 < n && !Double.isNaN(metres[hi + 1]) && metres[hi + 1] <= metres[i] + STRETCH_M / 2) {
                hi++;
            }
            int from = firstWithHeight(altitude, lo, i);
            int to = lastWithHeight(altitude, i, hi);
            double run = metres[to] - metres[from];
            Double grade = null;
            if (run >= SHORTEST_M) {
                double pct = (altitude.get(to).value() - altitude.get(from).value()) / run * 100;
                if (Math.abs(pct) <= STEEPEST_PCT) {
                    grade = Math.round(pct * 10) / 10.0;
                }
            }
            grades.add(new Sample(altitude.get(i).offsetSeconds(), grade));
        }
        return grades;
    }

    /** The distance at every reading: the device's where it has one, carried on by the speed where it has not. */
    private static double[] covered(List<Sample> distance, List<Sample> speed) {
        int n = distance.size();
        double[] metres = new double[n];
        double last = Double.NaN;
        for (int i = 0; i < n; i++) {
            Double read = distance.get(i).value();
            Double pace = i < speed.size() ? speed.get(i).value() : null;
            if (read != null) {
                last = read;
            } else if (pace != null && i > 0) {
                double seconds = distance.get(i).offsetSeconds() - distance.get(i - 1).offsetSeconds();
                last = (Double.isNaN(last) ? 0 : last) + pace * seconds;
            } else if (pace != null) {
                last = 0;
            }
            metres[i] = last;
        }
        return metres;
    }

    private static int firstWithHeight(List<Sample> altitude, int from, int to) {
        for (int k = from; k < to; k++) {
            if (altitude.get(k).value() != null) {
                return k;
            }
        }
        return to;
    }

    private static int lastWithHeight(List<Sample> altitude, int from, int to) {
        for (int k = to; k > from; k--) {
            if (altitude.get(k).value() != null) {
                return k;
            }
        }
        return from;
    }
}
