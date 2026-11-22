package app.myono.dto;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import app.myono.model.LabUnits;
import app.myono.util.SmoothPath;

/**
 * L'andamento di un esame, un punto per prelievo (25/10): il grafico della pagina di un esame, con la fascia del
 * riferimento del laboratorio. La geometria si calcola qui e non nel template, come per i carichi
 * ({@link BlockTrendView}).
 *
 * <p><b>Una unità sola sulla curva, quella dei più.</b> La stessa glicemia è 88 mg/dL in un laboratorio e 4,9 mmol/L in
 * un altro: i prelievi in un'altra unità si convertono ({@link app.myono.model.LabUnits}) e vanno sulla curva. L'unità
 * della curva è quella della maggior parte dei prelievi (a pari merito, quella del più recente), e la fascia viene dal
 * referto più recente scritto in quell'unità. Fino al 25/10 era l'unità dell'ultimo prelievo, qualunque fosse: l'ultimo
 * era l'emoglobina delle urine in mg/dl, e la curva ha convertito l'emoglobina del sangue in 15700 mg/dl.
 *
 * <p><b>Un valore che non torna non va sulla curva.</b> Anche se due esami diversi avessero un giorno la stessa chiave,
 * un valore che - nell'unità della curva - sta più di {@value #DOES_NOT_FIT} volte fuori dalla fascia (o dalla mediana,
 * senza fascia) va fra le «Misure diverse», con il suo numero: il crollo da 15,7 a 0,06 non si disegna. È la terza
 * difesa, dopo il campione nella chiave e la percentuale separata dal conteggio ({@link app.myono.model.LabAnalyte}).
 *
 * <p><b>Tre elenchi sotto la curva</b> (Luca, 25/10: <i>«separa i valori differenti tra loro e raggruppa in unica scheda
 * le conversioni»</i>): i prelievi nell'unità della curva, quelli convertiti (il numero del referto e quello sulla
 * curva), e le misure diverse, fuori dal grafico.
 *
 * <p><b>Il tempo vero sull'asse.</b> I prelievi arrivano a mesi irregolari: due a marzo e uno a ottobre non sono tre
 * punti equidistanti. Un estremo della fascia lontano dai valori (la ferritina va fino a 400, i valori stanno sotto 70)
 * non schiaccia la curva.
 *
 * @param unit l'unità della curva, scritta come la scrive il referto più recente in quell'unità
 * @param points i prelievi sulla curva, dal più vecchio, con il valore nell'unità della curva
 * @param rows tutti i prelievi, dal più recente, ognuno con il suo posto
 */
public record LabTrendView(String unit, List<Point> points, List<Row> rows) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public LabTrendView {
        points = points == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(points));
        rows = rows == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(rows));
    }

    /** Quante volte fuori dalla fascia (o dalla mediana) un valore smette di essere lo stesso esame. */
    public static final int DOES_NOT_FIT = 20;

    private static final double LEFT = 36;
    private static final double RIGHT = 300;
    private static final double TOP = 14;
    private static final double BOTTOM = 96;

    /** Una riga dell'asse: dove cade e cosa segna. */
    public record Rule(double y, String label) {
    }

    /** Un punto, e se il suo valore era fuori dal riferimento del suo referto. */
    public record Dot(double x, double y, boolean out) {
    }

    /** Un prelievo sulla curva: il suo valore nell'unità della curva. */
    public record Point(LabReading reading, BigDecimal value) {
    }

    /** Dove sta un prelievo: sulla curva nella sua unità, sulla curva convertito, o a parte e perché. */
    public enum Kind {
        SAME, CONVERTED, OTHER_UNIT, DOES_NOT_FIT;

        public boolean onCurve() {
            return this == SAME || this == CONVERTED;
        }
    }

    /**
     * Una riga dell'elenco sotto la curva.
     *
     * @param converted il valore nell'unità della curva, per un prelievo convertito; nullo altrimenti
     */
    public record Row(LabReading reading, BigDecimal converted, Kind kind) {

        /** Il valore convertito con la virgola della lingua; vuoto quando non c'è. */
        public String convertedLabel(Locale locale) {
            return LabLine.label(converted, locale);
        }

        public boolean onCurve() {
            return kind.onCurve();
        }
    }

    /** Le cifre di un valore convertito: quattro significative, quante ne scrive un laboratorio. */
    private static final MathContext SHOWN = new MathContext(4);

    /** L'andamento dallo storico del database, che arriva dal prelievo più recente. */
    public static LabTrendView of(List<LabReading> newestFirst) {
        if (newestFirst.isEmpty()) {
            return new LabTrendView("", List.of(), List.of());
        }
        String unit = unitOfMost(newestFirst);
        LabLine reference = newestFirst.stream().map(LabReading::line)
                .filter(line -> LabUnits.same(line.unit(), unit)).findFirst().orElseThrow();
        double[] fits = fitting(newestFirst, unit, reference);
        List<Point> points = new ArrayList<>();
        List<Row> rows = new ArrayList<>();
        for (LabReading reading : newestFirst) {
            LabLine line = reading.line();
            boolean same = LabUnits.same(line.unit(), unit);
            Optional<BigDecimal> value = same ? Optional.of(line.value())
                    : LabUnits.convert(line.key(), line.value(), line.unit(), unit)
                            .map(converted -> converted.round(SHOWN).stripTrailingZeros());
            if (value.isEmpty()) {
                rows.add(new Row(reading, null, Kind.OTHER_UNIT));
                continue;
            }
            double v = value.get().doubleValue();
            if (v < fits[0] || v > fits[1]) {
                rows.add(new Row(reading, null, Kind.DOES_NOT_FIT));
                continue;
            }
            points.add(new Point(reading, value.get()));
            rows.add(same ? new Row(reading, null, Kind.SAME) : new Row(reading, value.get(), Kind.CONVERTED));
        }
        Collections.reverse(points);
        String shown = reference.unit() == null ? "" : reference.unit();
        return new LabTrendView(shown, List.copyOf(points), List.copyOf(rows));
    }

    /** L'unità della maggior parte dei prelievi, nella forma che si confronta; a pari merito quella del più recente. */
    private static String unitOfMost(List<LabReading> newestFirst) {
        Map<String, Integer> count = new LinkedHashMap<>();
        for (LabReading reading : newestFirst) {
            count.merge(LabUnits.normal(reading.line().unit()), 1, Integer::sum);
        }
        // La mappa tiene l'ordine del primo incontro, cioè dal più recente: a pari merito vince il primo.
        String most = null;
        for (Map.Entry<String, Integer> entry : count.entrySet()) {
            if (most == null || entry.getValue() > count.get(most)) {
                most = entry.getKey();
            }
        }
        return most;
    }

    /**
     * Fin dove un valore è lo stesso esame, nell'unità della curva: {@value #DOES_NOT_FIT} volte la fascia del
     * riferimento, o la mediana dei prelievi in quell'unità quando il referto non ha la fascia.
     */
    private static double[] fitting(List<LabReading> newestFirst, String unit, LabLine reference) {
        double low = reference.refLow() == null ? 0 : reference.refLow().doubleValue();
        double high = reference.refHigh() == null ? 0 : reference.refHigh().doubleValue();
        if (high <= 0 && low <= 0) {
            double[] same = newestFirst.stream().map(LabReading::line).filter(line -> LabUnits.same(line.unit(), unit))
                    .mapToDouble(line -> line.value().doubleValue()).sorted().toArray();
            double median = same[same.length / 2];
            low = median;
            high = median;
        }
        double floor = low > 0 ? low / DOES_NOT_FIT : 0;
        double ceiling = high > 0 ? high * DOES_NOT_FIT : Double.MAX_VALUE;
        return new double[] {floor, ceiling};
    }

    /** I prelievi nell'unità della curva, dal più recente. */
    public List<Row> samples() {
        return rows.stream().filter(row -> row.kind() == Kind.SAME).toList();
    }

    /** I prelievi convertiti, in una scheda sola: il numero del referto e quello sulla curva. */
    public List<Row> converted() {
        return rows.stream().filter(row -> row.kind() == Kind.CONVERTED).toList();
    }

    /** Le misure diverse, fuori dal grafico: un'unità che non si sa convertire, o un valore che non torna. */
    public List<Row> apart() {
        return rows.stream().filter(row -> !row.onCurve()).toList();
    }

    /**
     * Il referto più recente scritto nell'unità della curva: il suo nome, la sua fascia, il suo riferimento in testa
     * alla pagina. Non l'ultimo prelievo: quello può essere in un'altra unità.
     */
    public LabLine reference() {
        return rows.stream().filter(row -> row.kind() == Kind.SAME).findFirst().map(row -> row.reading().line())
                .orElseGet(() -> latest().line());
    }

    /** L'ultimo valore sulla curva, nell'unità della curva: «4,069», anche quando il referto diceva 14,11 nmol/L. */
    public String nowLabel(Locale locale) {
        Point last = points.get(points.size() - 1);
        LabLine line = last.reading().line();
        String shown = LabLine.label(last.value(), locale);
        return line.qualifier() == null ? shown : line.qualifier() + " " + shown;
    }

    /** Sotto due prelievi non c'è un andamento da disegnare. */
    public boolean hasTrend() {
        return points.size() >= 2;
    }

    public LabReading latest() {
        return points.get(points.size() - 1).reading();
    }

    /** La differenza con il prelievo prima, con il segno: «−17», «+0,4». */
    public String deltaLabel(Locale locale) {
        BigDecimal delta = delta();
        String sign = delta.signum() > 0 ? "+" : delta.signum() < 0 ? "−" : "";
        return sign + LabLine.label(delta.abs(), locale);
    }

    public boolean isUp() {
        return hasTrend() && delta().signum() > 0;
    }

    public boolean isDown() {
        return hasTrend() && delta().signum() < 0;
    }

    private BigDecimal delta() {
        return points.get(points.size() - 1).value().subtract(points.get(points.size() - 2).value());
    }

    /** Le tre righe dell'asse: il valore più basso del grafico, il più alto e la metà. */
    public List<Rule> grid(Locale locale) {
        double low = low();
        double high = high();
        double middle = (low + high) / 2;
        return List.of(new Rule(y(high), label(high, locale)), new Rule(y(middle), label(middle, locale)),
                new Rule(y(low), label(low, locale)));
    }

    public List<Dot> dots() {
        List<Dot> out = new ArrayList<>(points.size());
        LocalDate first = points.get(0).reading().takenOn();
        long days = ChronoUnit.DAYS.between(first, latest().takenOn());
        for (int i = 0; i < points.size(); i++) {
            Point point = points.get(i);
            double share = days == 0 ? (points.size() == 1 ? 0.5 : i / (points.size() - 1.0))
                    : ChronoUnit.DAYS.between(first, point.reading().takenOn()) / (double) days;
            out.add(new Dot(LEFT + (RIGHT - LEFT) * share, y(point.value().doubleValue()),
                    point.reading().line().flag().out()));
        }
        return out;
    }

    public Dot lastDot() {
        List<Dot> all = dots();
        return all.get(all.size() - 1);
    }

    public String path() {
        return SmoothPath.through(dots().stream().map(dot -> new SmoothPath.Point(dot.x(), dot.y())).toList());
    }

    /** La fascia del riferimento ({@link #reference}): dove comincia in alto, o nullo senza riferimento. */
    public Double bandTop() {
        BigDecimal high = reference().refHigh();
        BigDecimal low = reference().refLow();
        if (high == null && low == null) {
            return null;
        }
        return y(high == null ? high() : Math.min(high.doubleValue(), high()));
    }

    /** Quanto è alta la fascia; nullo senza riferimento, o quando cade tutta fuori dal grafico. */
    public Double bandHeight() {
        Double top = bandTop();
        if (top == null) {
            return null;
        }
        BigDecimal low = reference().refLow();
        double bottom = y(low == null ? low() : Math.max(low.doubleValue(), low()));
        return bottom > top ? bottom - top : null;
    }

    /** La riga tratteggiata dell'estremo basso del riferimento, se cade nel grafico. */
    public Double lowEdgeY() {
        BigDecimal low = reference().refLow();
        return low == null || low.doubleValue() < low() || low.doubleValue() > high() ? null : y(low.doubleValue());
    }

    /** La riga tratteggiata dell'estremo alto del riferimento, se cade nel grafico. */
    public Double highEdgeY() {
        BigDecimal high = reference().refHigh();
        return high == null || high.doubleValue() < low() || high.doubleValue() > high() ? null : y(high.doubleValue());
    }

    /** «15 mar»: la data del primo e dell'ultimo prelievo sotto al grafico. */
    public String fromLabel(Locale locale) {
        return DateTimeFormatter.ofPattern("d MMM yy", locale).format(points.get(0).reading().takenOn());
    }

    /** Il giorno di un prelievo e il suo valore sulla curva, per il fumetto del dito (22/11), come li scrive la pagina. */
    public String dayLabel(Point point, Locale locale) {
        return DateTimeFormatter.ofPattern("d MMM yyyy", locale).format(point.reading().takenOn());
    }

    public String valueLabel(Point point, Locale locale) {
        return LabLine.label(point.value(), locale);
    }

    public String toLabel(Locale locale) {
        return DateTimeFormatter.ofPattern("d MMM yy", locale).format(latest().takenOn());
    }

    private double y(double value) {
        double share = (value - low()) / (high() - low());
        return BOTTOM - (BOTTOM - TOP) * share;
    }

    /**
     * Il fondo del grafico: il valore più basso, o l'estremo basso del riferimento se non è lontano. Lontano vuol dire
     * oltre lo spazio che i valori occupano: allargare fin lì schiaccerebbe la curva in una riga.
     */
    private double low() {
        double min = min();
        double span = span();
        BigDecimal ref = reference().refLow();
        double low = ref != null && ref.doubleValue() < min && min - ref.doubleValue() <= span ? ref.doubleValue() : min;
        return Math.max(0, low - span / 8);
    }

    private double high() {
        double max = max();
        double span = span();
        BigDecimal ref = reference().refHigh();
        double high = ref != null && ref.doubleValue() > max && ref.doubleValue() - max <= span ? ref.doubleValue() : max;
        return high + span / 8;
    }

    /** Lo spazio dei valori, mai zero: tre prelievi uguali hanno lo stesso un grafico. */
    private double span() {
        double span = max() - min();
        return span > 0 ? span : Math.max(1, Math.abs(max()) / 10);
    }

    private double min() {
        return points.stream().mapToDouble(point -> point.value().doubleValue()).min().orElse(0);
    }

    private double max() {
        return points.stream().mapToDouble(point -> point.value().doubleValue()).max().orElse(0);
    }

    /** Un'etichetta dell'asse: due cifre significative bastano a leggere una curva. */
    private static String label(double value, Locale locale) {
        BigDecimal number = BigDecimal.valueOf(value);
        int scale = value >= 100 ? 0 : value >= 10 ? 1 : 2;
        return LabLine.label(number.setScale(scale, RoundingMode.HALF_UP), locale);
    }
}
