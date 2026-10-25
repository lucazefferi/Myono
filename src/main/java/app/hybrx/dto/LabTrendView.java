package app.hybrx.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import app.hybrx.util.SmoothPath;

/**
 * L'andamento di un esame, un punto per prelievo (25/10): il grafico della pagina di un esame, con la fascia del
 * riferimento del laboratorio. La geometria si calcola qui e non nel template, come per i carichi
 * ({@link BlockTrendView}).
 *
 * <p><b>Una unità sola.</b> La stessa glicemia è 88 mg/dL in un laboratorio e 4,9 mmol/L in un altro: due numeri sulla
 * stessa curva sarebbero un crollo che non c'è. Il grafico tiene i prelievi nell'unità dell'ultimo, e gli altri restano
 * nelle righe sotto, con la loro. Hybrx non converte: la conversione dipende dall'esame, e un fattore sbagliato è un
 * valore falso detto con sicurezza.
 *
 * <p><b>Il tempo vero sull'asse.</b> I prelievi arrivano a mesi irregolari: due a marzo e uno a ottobre non sono tre
 * punti equidistanti. La fascia è il riferimento dell'ultimo referto, e si disegna solo per la parte che cade nel
 * grafico; un estremo lontano dai valori (la ferritina va fino a 400, i valori stanno sotto 70) non schiaccia la curva.
 *
 * @param readings i prelievi di questo esame, dal più vecchio, tutti nell'unità dell'ultimo
 * @param others quanti prelievi in un'altra unità restano fuori dal grafico
 */
public record LabTrendView(List<LabReading> readings, int others) {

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

    /** L'andamento dallo storico del database, che arriva dal prelievo più recente. */
    public static LabTrendView of(List<LabReading> newestFirst) {
        if (newestFirst.isEmpty()) {
            return new LabTrendView(List.of(), 0);
        }
        String unit = unitOf(newestFirst.get(0));
        List<LabReading> same = new ArrayList<>(newestFirst.stream()
                .filter(reading -> Objects.equals(unitOf(reading), unit)).toList());
        Collections.reverse(same);
        return new LabTrendView(List.copyOf(same), newestFirst.size() - same.size());
    }

    private static String unitOf(LabReading reading) {
        String unit = reading.line().unit();
        return unit == null ? "" : unit.strip().toLowerCase(Locale.ROOT).replace('μ', 'µ');
    }

    /** Sotto due prelievi non c'è un andamento da disegnare. */
    public boolean hasTrend() {
        return readings.size() >= 2;
    }

    public LabReading latest() {
        return readings.get(readings.size() - 1);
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
        return latest().line().value().subtract(readings.get(readings.size() - 2).line().value());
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
        List<Dot> out = new ArrayList<>(readings.size());
        LocalDate first = readings.get(0).takenOn();
        long days = ChronoUnit.DAYS.between(first, latest().takenOn());
        for (int i = 0; i < readings.size(); i++) {
            LabReading reading = readings.get(i);
            double share = days == 0 ? (readings.size() == 1 ? 0.5 : i / (readings.size() - 1.0))
                    : ChronoUnit.DAYS.between(first, reading.takenOn()) / (double) days;
            out.add(new Dot(LEFT + (RIGHT - LEFT) * share, y(reading.line().value().doubleValue()),
                    reading.line().flag().out()));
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
        return DateTimeFormatter.ofPattern("d MMM yy", locale).format(readings.get(0).takenOn());
    }

    public String toLabel(Locale locale) {
        return DateTimeFormatter.ofPattern("d MMM yy", locale).format(latest().takenOn());
    }

    /** I prelievi dal più recente, per le righe sotto al grafico. */
    public List<LabReading> newestFirst() {
        List<LabReading> reversed = new ArrayList<>(readings);
        Collections.reverse(reversed);
        return reversed;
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
        return readings.stream().mapToDouble(reading -> reading.line().value().doubleValue()).min().orElse(0);
    }

    private double max() {
        return readings.stream().mapToDouble(reading -> reading.line().value().doubleValue()).max().orElse(0);
    }

    /** Un'etichetta dell'asse: due cifre significative bastano a leggere una curva. */
    private static String label(double value, Locale locale) {
        BigDecimal number = BigDecimal.valueOf(value);
        int scale = value >= 100 ? 0 : value >= 10 ? 1 : 2;
        return LabLine.label(number.setScale(scale, RoundingMode.HALF_UP), locale);
    }
}
