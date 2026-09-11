package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * L'anello della condizione fisica è l'anello del marchio, tacche comprese.
 *
 * <p>Chiesto così: <i>"l'anello della condizione rendilo uguale all'anello del logo, quindi con
 * gradiente di colore e le due interruzioni"</i>. Le interruzioni però sono scritte due volte e in
 * due sistemi di coordinate diversi — nel marchio come estremi di due archi, nel gauge come due
 * cunei di una maschera, ruotati di novanta gradi perché il foglio di stile gira quell'SVG. Due
 * numeri che dicono la stessa cosa in posti diversi sono due numeri che divergono.
 *
 * <p>Quindi questo test non ricopia gli angoli: li <b>ricava</b> dal marchio, invertendo gli estremi
 * dei suoi archi, e poi ricalcola da lì dove devono cadere i cunei del gauge. Cambiare le tacche del
 * logo fa fallire questo test finché l'anello della condizione non le segue — che è esattamente il
 * lavoro che deve fare.
 */
class GaugeMatchesTheMarkTest {

    private static final Path BRAND = Path.of("src/main/resources/templates/fragments/brand.html");
    private static final Path GAUGE = Path.of("src/main/resources/templates/fragments/readiness-hero.html");

    /** Il centro e il raggio su cui è disegnato l'anello del marchio, nel suo viewBox da 64. */
    private static final double MARK_C = 32;

    /** Il centro del gauge nel suo viewBox da 140, e quanto lontano arrivano i cunei. */
    private static final double GAUGE_C = 70;
    private static final double WEDGE_R = 80;

    /**
     * Il foglio di stile ruota l'SVG del gauge di -90°, quindi un punto disegnato all'angolo θ
     * compare a θ-90. Per farlo comparire dove sta la tacca del marchio va scritto a θ+90.
     */
    private static final double ROTATION = 90;

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", "");
    }

    /** Gli angoli dei quattro estremi degli archi del marchio, in gradi. */
    private static List<Double> markGapAngles() throws IOException {
        Pattern arc = Pattern.compile(
                "M ([\\d.]+) ([\\d.]+) A ([\\d.]+) [\\d.]+ 0 [01] 1 ([\\d.]+) ([\\d.]+)");
        Matcher m = arc.matcher(read(BRAND));
        List<Double> angles = new ArrayList<>();
        while (m.find()) {
            angles.add(angleOf(Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2))));
            angles.add(angleOf(Double.parseDouble(m.group(4)), Double.parseDouble(m.group(5))));
        }
        return angles;
    }

    private static double angleOf(double x, double y) {
        double deg = Math.toDegrees(Math.atan2(y - MARK_C, x - MARK_C));
        return (deg + 360) % 360;
    }

    @Test
    @DisplayName("il marchio ha due archi, quindi quattro estremi, quindi due tacche")
    void theMarkIsBrokenTwice() throws IOException {
        assertThat(markGapAngles())
                .as("due archi per due interruzioni: un cerchio intero non ne avrebbe nessuna")
                .hasSize(4);
    }

    @Test
    @DisplayName("i cunei del gauge cadono dove cadono le tacche del marchio")
    void theNotchesLineUp() throws IOException {
        String gauge = read(GAUGE);

        for (double angle : markGapAngles()) {
            double local = (angle + ROTATION) % 360;
            double x = GAUGE_C + WEDGE_R * Math.cos(Math.toRadians(local));
            double y = GAUGE_C + WEDGE_R * Math.sin(Math.toRadians(local));

            assertThat(closestPointIn(gauge, x))
                    .as("una tacca del marchio a %.1f° va scritta a %.1f° nel gauge, cioè x=%.2f",
                            angle, local, x)
                    .isCloseTo(x, within(0.2));
            assertThat(closestPointIn(gauge, y))
                    .as("e y=%.2f", y)
                    .isCloseTo(y, within(0.2));
        }
    }

    /** Il numero più vicino a quello atteso, fra tutti quelli scritti nei cunei della maschera. */
    private static double closestPointIn(String gauge, double wanted) {
        Matcher numbers = Pattern.compile("[\\d.]+").matcher(wedgePaths(gauge));
        double best = Double.MAX_VALUE;
        while (numbers.find()) {
            double value = Double.parseDouble(numbers.group());
            if (Math.abs(value - wanted) < Math.abs(best - wanted)) {
                best = value;
            }
        }
        return best;
    }

    private static String wedgePaths(String gauge) {
        Matcher m = Pattern.compile("<path d=\"M70 70 [^\"]+\"").matcher(gauge);
        StringBuilder all = new StringBuilder();
        while (m.find()) {
            all.append(m.group()).append(' ');
        }
        assertThat(all.length()).as("i due cunei della maschera sono nel frammento").isGreaterThan(0);
        return all.toString();
    }

    @Test
    @DisplayName("e l'anello prende lo stesso gradiente, dagli stessi due token")
    void theRunIsTheMarkRun() throws IOException {
        String gauge = read(GAUGE);
        assertThat(gauge)
                .as("gli stessi due capi del marchio, quindi segue l'accento scelto dall'atleta")
                .contains("class=\"mark-stop-foot\"")
                .contains("class=\"mark-stop-head\"");

        assertThat(Files.readString(Path.of("src/main/resources/static/css/app.css")))
                .as("e l'arco e' dipinto con quel gradiente, non con un colore pieno")
                .contains("stroke: url(#gaugeRun);");
    }
}
