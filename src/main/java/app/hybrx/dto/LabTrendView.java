package app.hybrx.dto;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import app.hybrx.model.LabUnits;
import app.hybrx.util.SmoothPath;

/**
 * L'andamento di un esame, un punto per prelievo (25/10): il grafico della pagina di un esame, con la fascia del
 * riferimento del laboratorio. La geometria si calcola qui e non nel template, come per i carichi
 * ({@link BlockTrendView}).
 *
 * <p><b>Una unità sola sulla curva, quella dell'ultimo prelievo.</b> La stessa glicemia è 88 mg/dL in un laboratorio e
 * 4,9 mmol/L in un altro: due numeri sulla stessa curva sarebbero un crollo che non c'è. Dal 25/10 i prelievi in un'altra
 * unità si convertono ({@link app.hybrx.model.LabUnits}: il testosterone di giugno in ng/mL e quello di settembre in
 * nmol/L stanno sulla stessa curva) e la riga del prelievo dice il numero del referto e quello convertito; quello che non
 * si sa convertire resta fuori dalla curva, e nell'elenco sotto con il suo numero. Fino al 25/10 l'elenco teneva solo i
 * prelievi della curva, e la frase «lo trovi qui sotto» diceva il falso.
 *
 * <p><b>Il tempo vero sull'asse.</b> I prelievi arrivano a mesi irregolari: due a marzo e uno a ottobre non sono tre
 * punti equidistanti. La fascia è il riferimento dell'ultimo referto, e si disegna solo per la parte che cade nel
 * grafico; un estremo lontano dai valori (la ferritina va fino a 400, i valori stanno sotto 70) non schiaccia la curva.
 *
 * @param points i prelievi sulla curva, dal più vecchio, con il valore nell'unità dell'ultimo
 * @param rows tutti i prelievi, dal più recente: quelli sulla curva e quelli che non si sono potuti convertire
 * @param others quanti prelievi restano fuori dalla curva, perché la loro unità non si sa convertire
 */
public record LabTrendView(List<Point> points, List<Row> rows, int others) {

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

    /**
     * Una riga dell'elenco sotto la curva.
     *
     * @param converted il valore nell'unità della curva, quando il referto ne usava un'altra; nullo nella stessa unità
     * @param onCurve falso per un'unità che non si sa convertire
     */
    public record Row(LabReading reading, BigDecimal converted, boolean onCurve) {

        /** Il valore convertito con la virgola della lingua; vuoto quando non c'è. */
        public String convertedLabel(Locale locale) {
            return LabLine.label(converted, locale);
        }
    }

    /** Le cifre di un valore convertito: quattro significative, quante ne scrive un laboratorio. */
    private static final MathContext SHOWN = new MathContext(4);

    /** L'andamento dallo storico del database, che arriva dal prelievo più recente. */
    public static LabTrendView of(List<LabReading> newestFirst) {
        if (newestFirst.isEmpty()) {
            return new LabTrendView(List.of(), List.of(), 0);
        }
        LabLine latest = newestFirst.get(0).line();
        List<Point> points = new ArrayList<>();
        List<Row> rows = new ArrayList<>();
        for (LabReading reading : newestFirst) {
            LabLine line = reading.line();
            if (LabUnits.same(line.unit(), latest.unit())) {
                points.add(new Point(reading, line.value()));
                rows.add(new Row(reading, null, true));
                continue;
            }
            Optional<BigDecimal> converted = LabUnits.convert(line.key(), line.value(), line.unit(), latest.unit())
                    .map(value -> value.round(SHOWN).stripTrailingZeros());
            converted.ifPresent(value -> points.add(new Point(reading, value)));
            rows.add(new Row(reading, converted.orElse(null), converted.isPresent()));
        }
        Collections.reverse(points);
        return new LabTrendView(List.copyOf(points), List.copyOf(rows), newestFirst.size() - points.size());
    }

    /** Se almeno un prelievo sulla curva viene da un'altra unità: la frase sotto la curva lo dice. */
    public boolean anyConverted() {
        return rows.stream().anyMatch(row -> row.converted() != null);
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

    /** La fascia del riferimento dell'ultimo referto: dove comincia in alto, o nullo senza riferimento. */
    public Double bandTop() {
        BigDecimal high = latest().line().refHigh();
        BigDecimal low = latest().line().refLow();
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
        BigDecimal low = latest().line().refLow();
        double bottom = y(low == null ? low() : Math.max(low.doubleValue(), low()));
        return bottom > top ? bottom - top : null;
    }

    /** La riga tratteggiata dell'estremo basso del riferimento, se cade nel grafico. */
    public Double lowEdgeY() {
        BigDecimal low = latest().line().refLow();
        return low == null || low.doubleValue() < low() || low.doubleValue() > high() ? null : y(low.doubleValue());
    }

    /** La riga tratteggiata dell'estremo alto del riferimento, se cade nel grafico. */
    public Double highEdgeY() {
        BigDecimal high = latest().line().refHigh();
        return high == null || high.doubleValue() < low() || high.doubleValue() > high() ? null : y(high.doubleValue());
    }

    /** «15 mar»: la data del primo e dell'ultimo prelievo sotto al grafico. */
    public String fromLabel(Locale locale) {
        return DateTimeFormatter.ofPattern("d MMM yy", locale).format(points.get(0).reading().takenOn());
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
        BigDecimal ref = latest().line().refLow();
        double low = ref != null && ref.doubleValue() < min && min - ref.doubleValue() <= span ? ref.doubleValue() : min;
        return Math.max(0, low - span / 8);
    }

    private double high() {
        double max = max();
        double span = span();
        BigDecimal ref = latest().line().refHigh();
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
