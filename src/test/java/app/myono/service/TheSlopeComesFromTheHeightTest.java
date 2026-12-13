package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.repository.TelemetryQueryRepository.Sample;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The slope chart (13/12, Luca: «la pendenza»): worked out from the height and the distance, over fifty metres, with the
 * speed standing in for a distance the phone did not write, and a gap where there is nothing to measure.
 */
class TheSlopeComesFromTheHeightTest {

    @Test
    @DisplayName("una salita del 5% si legge 5%, anche con il barometro che tremola")
    void aClimbReadsAsItsSlope() {
        List<Sample> altitude = new ArrayList<>();
        List<Sample> distance = new ArrayList<>();
        for (int i = 0; i < 60; i++) {
            double metres = i * 5.0;
            altitude.add(new Sample(i * 2, 100 + metres * 0.05 + (i % 2 == 0 ? 0.3 : -0.3)));
            distance.add(new Sample(i * 2, metres));
        }
        List<Sample> grades = Grade.of(altitude, distance, blank(60));

        assertThat(grades.get(30).value()).isBetween(3.5, 6.5);
        assertThat(grades).hasSize(60);
        assertThat(grades.get(30).offsetSeconds()).isEqualTo(60);
    }

    @Test
    @DisplayName("senza la distanza la fa la velocità; senza quota, o fermo, è un buco")
    void theSpeedStandsInAndTheRestIsAGap() {
        List<Sample> altitude = new ArrayList<>();
        List<Sample> speed = new ArrayList<>();
        for (int i = 0; i < 60; i++) {
            altitude.add(new Sample(i * 2, i < 50 ? 200 - i * 2 * 3.0 * 0.04 : null));
            speed.add(new Sample(i * 2, i < 40 ? 3.0 : 0.0));
        }
        List<Sample> grades = Grade.of(altitude, blank(60), speed);

        assertThat(grades.get(20).value()).as("discesa del 4%").isBetween(-4.5, -3.5);
        assertThat(grades.get(45).value()).as("fermo: niente pendenza").isNull();
        assertThat(grades.get(55).value()).as("niente quota").isNull();
    }

    @Test
    @DisplayName("un salto di quota che nessuna strada ha non è una pendenza")
    void anImpossibleJumpIsAGap() {
        List<Sample> altitude = List.of(new Sample(0, 100.0), new Sample(5, 100.0), new Sample(10, 160.0),
                new Sample(15, 160.0), new Sample(20, 160.0));
        List<Sample> distance = List.of(new Sample(0, 0.0), new Sample(5, 15.0), new Sample(10, 30.0),
                new Sample(15, 45.0), new Sample(20, 60.0));

        assertThat(Grade.of(altitude, distance, blank(5))).extracting(Sample::value).allMatch(v -> v == null || v == 0.0);
    }

    private static List<Sample> blank(int n) {
        List<Sample> samples = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            samples.add(new Sample(i * 2, null));
        }
        return samples;
    }
}
