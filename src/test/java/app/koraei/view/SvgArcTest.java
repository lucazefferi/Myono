package app.koraei.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * An SVG arc whose ends are further apart than its own diameter, which the browser silently repairs.
 *
 * <p>Reported as a clipped icon: <i>"l'icona del messaggio a sinistra del microfono è leggermente
 * tagliata sulla parte sinistra"</i>. The speech bubble's last arc ran from (4, 18.4) to (13, 4)
 * with a radius of 8 — but those two points are 16.98 apart, and a circle of radius 8 is only 16
 * across. No such arc exists.
 *
 * <p>The specification does not reject that. It says the radii are to be scaled up until an arc is
 * possible, so the browser drew a bigger circle than the author asked for. The enlarged arc bulged
 * to the left, the ink reached x = -0.89, and everything outside the viewBox was cut off. Nothing
 * fails, nothing logs, and the drawing is wrong by a hair on one side of one icon.
 *
 * <p>Checkable without a browser, which is why it is checked here: the chord is arithmetic on the
 * path data. The test walks every path in every template, tracks the current point through the
 * commands, and refuses an arc it would have to enlarge.
 *
 * <p>It does not check that a drawing stays inside its box — some deliberately do not, and should:
 * the Union Jack's arms are strokes 13 units wide centred on the edge, half of which is meant to be
 * cut. That needs a browser and lives in the walkthrough scripts.
 */
class SvgArcTest {

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");
    private static final Path STATIC = Path.of("src/main/resources/static");

    private static final Pattern PATH_D = Pattern.compile("\\sd=\"([^\"]+)\"");
    /** One command letter and the run of numbers after it. */
    private static final Pattern COMANDO = Pattern.compile("([MmLlHhVvCcSsQqTtAaZz])([^MmLlHhVvCcSsQqTtAaZz]*)");
    private static final Pattern NUMERO = Pattern.compile("-?\\d*\\.?\\d+(?:[eE][-+]?\\d+)?");

    private record Guaio(String file, String comando, double corda, double diametro) {
        @Override
        public String toString() {
            return "%s: arc with radii giving a diameter of %.2f across a chord of %.2f — the browser "
                    .formatted(file, diametro, corda)
                    + "will enlarge it and the drawing will not be the one written down (" + comando + ")";
        }
    }

    @Test
    @DisplayName("no arc is asked to span further than its own diameter")
    void noArcIsImpossible() throws IOException {
        List<Guaio> guai = new ArrayList<>();

        for (Path radice : new Path[] {TEMPLATES, STATIC}) {
            try (Stream<Path> file = Files.walk(radice)) {
                for (Path f : file.filter(SvgArcTest::disegna).toList()) {
                    String contenuto = Files.readString(f, StandardCharsets.UTF_8);
                    Matcher d = PATH_D.matcher(contenuto);
                    while (d.find()) {
                        guai.addAll(archiImpossibili(f.getFileName().toString(), d.group(1)));
                    }
                }
            }
        }

        assertThat(guai).isEmpty();
    }

    private static boolean disegna(Path f) {
        String nome = f.toString();
        return nome.endsWith(".html") || nome.endsWith(".svg");
    }

    /**
     * Walks one path, tracking where the pen is, and reports every arc that cannot be drawn.
     *
     * <p>Only the current point matters, so curves are followed to their end point without being
     * evaluated. An unknown command would leave the pen in the wrong place and turn this into a test
     * that quietly passes, so the walk stops at the first one it cannot follow.
     */
    private static List<Guaio> archiImpossibili(String file, String d) {
        List<Guaio> guai = new ArrayList<>();
        double x = 0;
        double y = 0;
        double partenzaX = 0;
        double partenzaY = 0;

        Matcher c = COMANDO.matcher(d);
        while (c.find()) {
            char lettera = c.group(1).charAt(0);
            List<Double> n = numeri(c.group(2));
            boolean relativo = Character.isLowerCase(lettera);
            char tipo = Character.toUpperCase(lettera);

            // Passi per comando, e quante coordinate del passo sono l'estremo finale.
            int passo = switch (tipo) {
                case 'M', 'L', 'T' -> 2;
                case 'H', 'V' -> 1;
                case 'C' -> 6;
                case 'S', 'Q' -> 4;
                case 'A' -> 7;
                case 'Z' -> 0;
                default -> -1;
            };
            if (passo < 0) {
                throw new IllegalStateException(file + ": unknown path command '" + lettera + "'");
            }
            if (tipo == 'Z') {
                x = partenzaX;
                y = partenzaY;
                continue;
            }
            for (int i = 0; i + passo <= n.size(); i += passo) {
                double fineX;
                double fineY;
                switch (tipo) {
                    case 'H' -> { fineX = relativo ? x + n.get(i) : n.get(i); fineY = y; }
                    case 'V' -> { fineX = x; fineY = relativo ? y + n.get(i) : n.get(i); }
                    default -> {
                        fineX = relativo ? x + n.get(i + passo - 2) : n.get(i + passo - 2);
                        fineY = relativo ? y + n.get(i + passo - 1) : n.get(i + passo - 1);
                    }
                }
                if (tipo == 'A') {
                    double rx = Math.abs(n.get(i));
                    double ry = Math.abs(n.get(i + 1));
                    double corda = Math.hypot(fineX - x, fineY - y);
                    // Exact only for a circular arc; for an ellipse the smaller radius is the honest
                    // bound, and an arc failing even that is failing for certain.
                    double diametro = 2 * Math.min(rx, ry);
                    if (rx > 0 && ry > 0 && corda > diametro + 0.01) {
                        guai.add(new Guaio(file, lettera + " " + n.subList(i, i + passo), corda, diametro));
                    }
                }
                x = fineX;
                y = fineY;
                if (tipo == 'M' && i == 0) {
                    partenzaX = x;
                    partenzaY = y;
                }
            }
        }
        return guai;
    }

    private static List<Double> numeri(String testo) {
        List<Double> fuori = new ArrayList<>();
        Matcher m = NUMERO.matcher(testo);
        while (m.find()) {
            fuori.add(Double.parseDouble(m.group()));
        }
        return fuori;
    }
}
