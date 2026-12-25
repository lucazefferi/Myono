package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.HeartSlices;

/**
 * The heart-rate preview of a workout draws averages, not picked readings (20/12, Luca on a friend's gym session on the
 * profile: «il battito è mostrato male» - forty readings chosen to keep the peaks, in a 48-point box, were a row of spikes).
 * The house rule for charts: a period with more readings than points draws averages.
 */
class TheHeartPreviewIsAveragedTest {

    @Test
    @DisplayName("un'ora che sale da 100 a 160 con un rumore di ±30 è una linea che sale, senza punte")
    void theNoiseIsAveragedAway() {
        List<Integer> offsets = new ArrayList<>();
        List<Double> bpm = new ArrayList<>();
        for (int s = 0; s < 3600; s += 2) {
            offsets.add(s);
            bpm.add(100 + 60.0 * s / 3600 + (s % 4 == 0 ? 30 : -30));
        }
        List<HeartPreview.Slice> points = HeartSlices.of(offsets, bpm);
        assertThat(points).hasSizeLessThanOrEqualTo(HeartPreview.POINTS);
        for (int i = 1; i < points.size(); i++) {
            assertThat(points.get(i).bpm()).as("il punto %d sale", i).isGreaterThan(points.get(i - 1).bpm());
        }
        assertThat(HeartPreview.of(HeartSlices.of(offsets, bpm))).isNotNull();
    }

    @Test
    @DisplayName("un buco nelle letture non inventa punti: un tratto senza letture resta senza")
    void aGapHasNoPoints() {
        List<Integer> offsets = new ArrayList<>(List.of(0, 10, 20, 3000, 3010, 3020));
        List<Double> bpm = new ArrayList<>(List.of(120.0, 122.0, 124.0, 140.0, 141.0, 142.0));
        assertThat(HeartSlices.of(offsets, bpm)).hasSize(2);
    }
}
