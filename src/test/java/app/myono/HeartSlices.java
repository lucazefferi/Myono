package app.myono;

import java.util.ArrayList;
import java.util.List;

import app.myono.dto.HeartPreview;
import app.myono.dto.HeartPreview.Slice;

/**
 * The slices of a heart-rate line counted in Java, as {@link HeartPreview} did until 25/12: the readings a test writes by
 * hand, and the reference the database's count is compared with ({@code TheTelemetryReadsAsItWasRecordedIT}).
 */
public final class HeartSlices {

    private HeartSlices() {
    }

    /** @param offsets the seconds of each reading from the first, in order; {@code bpm} the readings, one per offset */
    public static List<Slice> of(List<Integer> offsets, List<Double> bpm) {
        double first = offsets.getFirst();
        double span = offsets.getLast() - first;
        double[] seconds = new double[HeartPreview.POINTS];
        double[] beats = new double[HeartPreview.POINTS];
        int[] count = new int[HeartPreview.POINTS];
        for (int i = 0; i < offsets.size(); i++) {
            int slice = span <= 0 ? 0
                    : (int) Math.min(HeartPreview.POINTS - 1, Math.floor((offsets.get(i) - first) / span * HeartPreview.POINTS));
            seconds[slice] += offsets.get(i);
            beats[slice] += bpm.get(i);
            count[slice]++;
        }
        List<Slice> out = new ArrayList<>();
        for (int slice = 0; slice < HeartPreview.POINTS; slice++) {
            if (count[slice] > 0) {
                out.add(new Slice(count[slice], seconds[slice] / count[slice], beats[slice] / count[slice]));
            }
        }
        return out;
    }
}
