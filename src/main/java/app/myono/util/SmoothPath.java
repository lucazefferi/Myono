package app.myono.util;

import java.util.List;
import java.util.Locale;

/**
 * Una spezzata resa come curva, per i grafici che leggono un andamento nel tempo.
 *
 * <p><b>Chiesto così:</b> <i>"metterei che tutti i grafici periodizzati in app devono avere
 * andamento tangenziale curvo, non a linee rette"</i>. I grafici erano {@code <polyline>}: segmenti
 * dritti con un angolo su ogni punto, che su una serie di sedute o di pesate legge come una
 * successione di scalini invece che come un andamento.
 *
 * <p><b>Monotona (Fritsch–Carlson), e non una spline qualunque</b>, ed è la parte che conta. Una
 * Catmull-Rom passa per i punti ma fra due di essi può uscire dall'intervallo: fra 60 kg e 62,5 kg
 * disegna una gobba a 63, cioè un carico che l'atleta non ha mai sollevato. Qui la pendenza a ogni
 * punto viene smorzata finché la curva resta dentro ai due valori che collega, quindi <b>la curva
 * non inventa mai un massimo che i dati non hanno</b> — e un tratto piatto resta piatto invece di
 * ondeggiare.
 *
 * <p>Restituisce il {@code d} di un {@code <path>}: cubiche di Bézier, un segmento per intervallo,
 * con i punti di controllo a un terzo dell'intervallo — la forma standard per una interpolazione
 * cubica di Hermite.
 */
public final class SmoothPath {

    private SmoothPath() {
    }

    /** Un punto del grafico, già nelle coordinate del disegno. */
    public record Point(double x, double y) {
    }

    /**
     * @param points i punti in ordine di ascissa crescente, almeno due
     * @return il {@code d} della curva, o una stringa vuota quando non c'è niente da disegnare
     */
    public static String through(List<Point> points) {
        if (points == null || points.size() < 2) {
            return "";
        }
        int n = points.size();
        double[] x = new double[n];
        double[] y = new double[n];
        for (int i = 0; i < n; i++) {
            x[i] = points.get(i).x();
            y[i] = points.get(i).y();
        }

        // La pendenza di ogni intervallo, e quella provvisoria di ogni punto: la media dei due
        // intervalli che lo toccano, zero dove cambia verso - un massimo o un minimo locale deve
        // restare un punto di inversione, non diventare una gobba.
        double[] delta = new double[n - 1];
        for (int i = 0; i < n - 1; i++) {
            double dx = x[i + 1] - x[i];
            delta[i] = dx == 0 ? 0 : (y[i + 1] - y[i]) / dx;
        }
        double[] m = new double[n];
        m[0] = delta[0];
        m[n - 1] = delta[n - 2];
        for (int i = 1; i < n - 1; i++) {
            m[i] = delta[i - 1] * delta[i] <= 0 ? 0 : (delta[i - 1] + delta[i]) / 2;
        }

        // Lo smorzamento di Fritsch-Carlson: dove le pendenze chiedono piu' di quanto l'intervallo
        // conceda, si riducono. E' cio' che tiene la curva dentro ai due valori che collega.
        for (int i = 0; i < n - 1; i++) {
            if (delta[i] == 0) {
                m[i] = 0;
                m[i + 1] = 0;
                continue;
            }
            double a = m[i] / delta[i];
            double b = m[i + 1] / delta[i];
            double s = a * a + b * b;
            if (s > 9) {
                double t = 3 / Math.sqrt(s);
                m[i] = t * a * delta[i];
                m[i + 1] = t * b * delta[i];
            }
        }

        StringBuilder d = new StringBuilder(24 * n);
        d.append(String.format(Locale.ROOT, "M %.2f %.2f", x[0], y[0]));
        for (int i = 0; i < n - 1; i++) {
            double h = (x[i + 1] - x[i]) / 3;
            d.append(String.format(Locale.ROOT, " C %.2f %.2f %.2f %.2f %.2f %.2f",
                    x[i] + h, y[i] + m[i] * h,
                    x[i + 1] - h, y[i + 1] - m[i + 1] * h,
                    x[i + 1], y[i + 1]));
        }
        return d.toString();
    }

    /**
     * La fascia attorno a una media (22/11, la regola dei grafici in {@code src/main/resources/CLAUDE.md}): il bordo
     * di sopra da sinistra a destra, quello di sotto da destra a sinistra, chiusa. Tutti e due i bordi con la stessa
     * curva della linea, così la fascia e la media non si incrociano dove la linea non lo fa.
     *
     * @param upper il bordo alto, da sinistra
     * @param lower il bordo basso, da sinistra, con gli stessi x
     * @return vuoto con meno di due punti, come {@link #through}
     */
    public static String band(List<Point> upper, List<Point> lower) {
        if (upper == null || lower == null || upper.size() < 2 || upper.size() != lower.size()) {
            return "";
        }
        List<Point> back = new java.util.ArrayList<>(lower);
        java.util.Collections.reverse(back);
        String bottom = through(back);
        // Il bordo di sotto comincia dove finisce quello di sopra con una retta verticale, e i suoi archi seguono.
        String afterMove = bottom.substring(bottom.indexOf(" C"));
        return through(upper)
                + String.format(Locale.ROOT, " L %.2f %.2f", back.get(0).x(), back.get(0).y())
                + afterMove + " Z";
    }
}
