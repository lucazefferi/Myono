package app.hybrx.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import app.hybrx.model.PhoneFigure;
import app.hybrx.util.SmoothPath;

/**
 * La pagina dell'andamento di un numero del telefono: le tre medie, la curva e l'elenco dei periodi (23/10).
 *
 * <p>La curva è quella del «Trend carichi» ({@link LoadTrendView}): lo stesso riquadro, la stessa linea morbida, gli
 * stessi pallini con l'ultimo pieno - <i>«stesso stile dei grafici»</i>. Un punto è la media di una settimana, o di un
 * mese quando le settimane sono troppe per la larghezza di un telefono; la geometria arriva calcolata, come lì.
 *
 * @param figure   quale numero
 * @param averages le tre medie e il primo giorno, o null se non c'è nessun giorno letto
 * @param points   i punti della curva, dal più vecchio
 * @param byMonth  se un punto è un mese invece di una settimana
 */
public record PhoneHistoryView(PhoneFigure figure, Averages averages, List<Point> points, boolean byMonth) {

    /** Il riquadro del disegno, in coordinate SVG: gli stessi numeri del trend carichi e del template. */
    private static final double LEFT = 36;
    private static final double RIGHT = 300;
    private static final double TOP = 18;
    private static final double BOTTOM = 92;

    /** Le sette ore della linea tratteggiata del sonno: la soglia sotto cui il coach dice «dorme poco». */
    public static final int SLEEP_GUIDE_MINUTES = 7 * 60;

    /**
     * Un punto della curva: la media dei giorni letti di una settimana (da lunedì) o di un mese.
     *
     * @param from   il primo giorno del periodo
     * @param days   quanti giorni hanno una lettura
     * @param value  la media del numero; minuti per il sonno
     * @param active la media delle calorie attive, solo per le calorie
     */
    public record Point(LocalDate from, int days, BigDecimal value, BigDecimal active) {
    }

    /**
     * Le tre medie della pagina e da quando c'è il primo dato.
     *
     * @param first     il primo giorno letto nella finestra
     * @param days      quanti giorni letti in tutto
     * @param all       la media storica
     * @param weekDays  quanti giorni letti negli ultimi sette
     * @param week      la loro media, o null
     * @param monthDays quanti giorni letti negli ultimi trenta
     * @param month     la loro media, o null
     */
    public record Averages(LocalDate first, int days, BigDecimal all, int weekDays, BigDecimal week, int monthDays,
            BigDecimal month) {
    }

    /** Nessun giorno letto: la pagina dice come si riempie. */
    public static PhoneHistoryView empty(PhoneFigure figure) {
        return new PhoneHistoryView(figure, null, List.of(), false);
    }

    public boolean hasData() {
        return averages != null;
    }

    /** Due punti fanno una curva; con uno solo la pagina mostra le medie e l'elenco. */
    public boolean hasTrend() {
        return points.size() >= 2;
    }

    public boolean isSleep() {
        return figure == PhoneFigure.SLEEP;
    }

    // ---------- i numeri come si leggono ----------

    /** «8.607», «2.503 kcal» senza unità, «6h 21m»: l'unità la scrive il template, dove serve. */
    public String label(BigDecimal value, Locale locale) {
        if (value == null) {
            return "—";
        }
        int whole = value.setScale(0, RoundingMode.HALF_UP).intValue();
        return isSleep() ? hoursAndMinutes(whole) : NumberFormat.getIntegerInstance(locale).format(whole);
    }

    private static String hoursAndMinutes(int minutes) {
        return (minutes / 60) + "h " + String.format(Locale.ROOT, "%02d", minutes % 60) + "m";
    }

    /** Il primo giorno letto: «12 set». */
    public String firstLabel(Locale locale) {
        return DateTimeFormatter.ofPattern("d MMMM", locale).format(averages.first());
    }

    /** Il primo giorno letto, corto: «12/09». Una data, non un istante: nessuna zona da scegliere. */
    public String firstShortLabel() {
        return DateTimeFormatter.ofPattern("dd/MM").format(averages.first());
    }

    // ---------- la testa della curva ----------

    public Point latest() {
        return points.get(points.size() - 1);
    }

    /** Quanto è cambiato l'ultimo periodo rispetto a quello prima, arrotondato come si legge. */
    private int delta() {
        return rounded(latest().value()) - rounded(points.get(points.size() - 2).value());
    }

    private static int rounded(BigDecimal value) {
        return value.setScale(0, RoundingMode.HALF_UP).intValue();
    }

    public boolean isUp() {
        return delta() > 0;
    }

    public boolean isDown() {
        return delta() < 0;
    }

    /** «+1.475», «−3 min»: il segno meno vero, non il trattino. */
    public String deltaLabel(Locale locale) {
        int delta = delta();
        String sign = delta > 0 ? "+" : delta < 0 ? "−" : "";
        String amount = NumberFormat.getIntegerInstance(locale).format(Math.abs(delta));
        return sign + amount + (isSleep() ? " min" : "");
    }

    // ---------- la curva ----------

    /** Una riga dell'asse: dove cade e che numero segna. */
    public record Rule(double y, String label) {
    }

    /**
     * Le tre righe dell'asse: il periodo più alto, quello più basso e la metà, come nel trend carichi. Sul sonno vanno
     * dalla notte più corta alla più lunga comprese le sette ore, o le righe si stringerebbero in un angolo della scala.
     */
    public List<Rule> grid(Locale locale) {
        double low = scaleLow();
        double high = scaleHigh();
        double middle = (low + high) / 2;
        return List.of(new Rule(y(high), label(BigDecimal.valueOf(high), locale)),
                new Rule(y(middle), label(BigDecimal.valueOf(middle), locale)),
                new Rule(y(low), label(BigDecimal.valueOf(low), locale)));
    }

    public String path() {
        return SmoothPath.through(dots());
    }

    public List<SmoothPath.Point> dots() {
        int n = points.size();
        List<SmoothPath.Point> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            double x = n == 1 ? (LEFT + RIGHT) / 2 : LEFT + (RIGHT - LEFT) * i / (n - 1.0);
            out.add(new SmoothPath.Point(x, y(points.get(i).value().doubleValue())));
        }
        return out;
    }

    public SmoothPath.Point lastDot() {
        List<SmoothPath.Point> all = dots();
        return all.get(all.size() - 1);
    }

    /** Dove cade la linea delle sette ore, o null: c'è solo sul sonno, e la scala la comprende sempre. */
    public Double guideY() {
        return isSleep() ? y(SLEEP_GUIDE_MINUTES) : null;
    }

    private double scaleLow() {
        return isSleep() ? Math.min(lowest(), SLEEP_GUIDE_MINUTES) : lowest();
    }

    private double scaleHigh() {
        return isSleep() ? Math.max(highest(), SLEEP_GUIDE_MINUTES) : highest();
    }

    private double lowest() {
        return points.stream().mapToDouble(point -> point.value().doubleValue()).min().orElse(0);
    }

    private double highest() {
        return points.stream().mapToDouble(point -> point.value().doubleValue()).max().orElse(0);
    }

    /**
     * Dove cade un valore nel riquadro. La scala ha un margine sopra e sotto, come nel trend carichi, e sul sonno
     * comprende le sette ore: una linea guida fuori dal disegno non guida niente.
     */
    private double y(double value) {
        double low = scaleLow();
        double high = scaleHigh();
        double margin = Math.max((high - low) * 0.15, isSleep() ? 10 : 50);
        low -= margin;
        high += margin;
        return BOTTOM - (BOTTOM - TOP) * (value - low) / (high - low);
    }

    // ---------- l'elenco ----------

    /** I periodi dal più recente, che è l'ordine in cui si legge un elenco di date. */
    public List<Point> newestFirst() {
        List<Point> reversed = new ArrayList<>(points);
        Collections.reverse(reversed);
        return reversed;
    }

    /** «19–25 ott», «28 set–4 ott», o «ottobre 2026» per un mese. */
    public String periodLabel(Point point, Locale locale) {
        if (byMonth) {
            return DateTimeFormatter.ofPattern("LLLL yyyy", locale).format(point.from());
        }
        LocalDate end = point.from().plusDays(6);
        DateTimeFormatter dayAndMonth = DateTimeFormatter.ofPattern("d MMM", locale);
        String from = point.from().getMonth() == end.getMonth()
                ? String.valueOf(point.from().getDayOfMonth()) : dayAndMonth.format(point.from());
        return from + "–" + dayAndMonth.format(end);
    }

    /** La prima e l'ultima data sotto la curva. */
    public String spanLabel(Point point, Locale locale) {
        return DateTimeFormatter.ofPattern(byMonth ? "MMM yyyy" : "d MMM", locale).format(point.from());
    }
}
