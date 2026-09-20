package app.hybrx.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.util.SmoothPath.Point;

/**
 * La curva dei grafici: <i>"tutti i grafici periodizzati in app devono avere andamento tangenziale
 * curvo, non a linee rette"</i>.
 *
 * <p>La prova che conta è la terza. Una curva che passa per i punti è facile; una curva che non
 * inventa nulla <b>fra</b> i punti non lo è — una spline qualunque, fra 60 kg e 62,5 kg, disegna
 * una gobba a 63, cioè un carico che l'atleta non ha mai sollevato. Su un grafico di carichi questo
 * non è un vezzo di disegno: è una cifra falsa, e la regola della casa è che ogni numero mostrato
 * sia un numero misurato.
 */
class SmoothPathTest {

    /** I punti che la curva tocca davvero, ricavati dal comando finale di ogni cubica. */
    private static List<Point> anchors(String d) {
        List<Point> out = new ArrayList<>();
        Matcher m = Pattern.compile("M (-?\\d+\\.\\d+) (-?\\d+\\.\\d+)").matcher(d);
        if (m.find()) {
            out.add(new Point(Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2))));
        }
        Matcher c = Pattern.compile(
                "C -?\\d+\\.\\d+ -?\\d+\\.\\d+ -?\\d+\\.\\d+ -?\\d+\\.\\d+ (-?\\d+\\.\\d+) (-?\\d+\\.\\d+)")
                .matcher(d);
        while (c.find()) {
            out.add(new Point(Double.parseDouble(c.group(1)), Double.parseDouble(c.group(2))));
        }
        return out;
    }

    /** Il valore della cubica di un intervallo a una frazione t, per guardarci dentro. */
    private static double at(Point p0, Point c1, Point c2, Point p3, double t) {
        double u = 1 - t;
        return u * u * u * p0.y() + 3 * u * u * t * c1.y() + 3 * u * t * t * c2.y() + t * t * t * p3.y();
    }

    private static List<Point> control(String d) {
        List<Point> out = new ArrayList<>();
        Matcher m = Pattern.compile("M (-?\\d+\\.\\d+) (-?\\d+\\.\\d+)").matcher(d);
        m.find();
        out.add(new Point(Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2))));
        Matcher c = Pattern.compile("C (-?\\d+\\.\\d+) (-?\\d+\\.\\d+) (-?\\d+\\.\\d+) (-?\\d+\\.\\d+)"
                + " (-?\\d+\\.\\d+) (-?\\d+\\.\\d+)").matcher(d);
        while (c.find()) {
            for (int g = 1; g <= 5; g += 2) {
                out.add(new Point(Double.parseDouble(c.group(g)), Double.parseDouble(c.group(g + 1))));
            }
        }
        return out;
    }

    @Test
    @DisplayName("e' una curva, non una spezzata: cubiche, una per intervallo")
    void itDrawsCubics() {
        String d = SmoothPath.through(List.of(
                new Point(0, 90), new Point(10, 70), new Point(20, 75), new Point(30, 40)));

        assertThat(d).startsWith("M 0.00 90.00");
        assertThat(d.split("C", -1)).as("tre intervalli, tre cubiche").hasSize(4);
    }

    @Test
    @DisplayName("passa per tutti i punti che le vengono dati")
    void itPassesThroughEveryPoint() {
        List<Point> punti = List.of(new Point(0, 90), new Point(10, 70),
                new Point(20, 75), new Point(30, 40));

        assertThat(anchors(SmoothPath.through(punti))).isEqualTo(punti);
    }

    /**
     * <b>E non inventa niente fra un punto e l'altro.</b> Campionata fitta, ogni tratto resta
     * dentro ai due valori che collega: nessuna gobba sopra il massimo, nessuna conca sotto il
     * minimo.
     */
    @Test
    @DisplayName("non esce mai dall'intervallo fra due punti: niente carichi mai sollevati")
    void itNeverOvershoots() {
        List<Point> punti = List.of(new Point(0, 92), new Point(40, 92), new Point(80, 70),
                new Point(120, 70), new Point(160, 30), new Point(200, 64), new Point(240, 18));
        List<Point> p = control(SmoothPath.through(punti));

        for (int i = 0; i + 3 < p.size(); i += 3) {
            double basso = Math.min(p.get(i).y(), p.get(i + 3).y());
            double alto = Math.max(p.get(i).y(), p.get(i + 3).y());
            for (int k = 0; k <= 20; k++) {
                double y = at(p.get(i), p.get(i + 1), p.get(i + 2), p.get(i + 3), k / 20.0);
                assertThat(y)
                        .as("il tratto fra %s e %s resta fra %s e %s", p.get(i), p.get(i + 3), basso, alto)
                        .isBetween(basso - 0.01, alto + 0.01);
            }
        }
    }

    @Test
    @DisplayName("un tratto piatto resta piatto, invece di ondeggiare")
    void aFlatRunStaysFlat() {
        String d = SmoothPath.through(List.of(new Point(0, 50), new Point(10, 50),
                new Point(20, 50), new Point(30, 20)));

        assertThat(d).as("i primi due intervalli non hanno nessuna pendenza")
                .contains("C 3.33 50.00 6.67 50.00 10.00 50.00")
                .contains("C 13.33 50.00 16.67 50.00 20.00 50.00");
    }

    @Test
    @DisplayName("meno di due punti non sono un andamento")
    void notEnoughToDraw() {
        assertThat(SmoothPath.through(List.of(new Point(1, 1)))).isEmpty();
        assertThat(SmoothPath.through(List.of())).isEmpty();
        assertThat(SmoothPath.through(null)).isEmpty();
    }
}
