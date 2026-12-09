package app.myono.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import app.myono.model.PhoneFigure;
import app.myono.util.SmoothPath;

/**
 * La pagina dell'andamento di un numero del telefono: la curva del periodo scelto, le tre medie e l'elenco (23/10).
 *
 * <p>La curva è quella del «Trend carichi» ({@link LoadTrendView}): lo stesso riquadro, la stessa linea morbida, gli
 * stessi pallini con l'ultimo pieno - <i>«stesso stile dei grafici»</i>. Il periodo lo sceglie l'atleta, con il
 * selettore sopra la curva (23/10: <i>«"s" "m" "all" rispettivamente per vedere grafico degli ultimi 7 giorni, grafico
 * delle ultime 4 settimane con media settimanale e tutto lo storico con media settimanale o mensile in base a quanto
 * tempo di storico si ha»</i>): un punto è un giorno, una settimana o un mese ({@link Unit}).
 *
 * @param figure   quale numero
 * @param averages le tre medie e il primo giorno, o null se non c'è nessun giorno letto
 * @param points   i punti della curva, dal più vecchio
 * @param range    il periodo scelto
 * @param unit     quanto vale un punto
 * @param slotFrom il primo posto dell'asse: il primo dei sette giorni, la prima delle quattro settimane, il primo punto
 * @param slotTo   l'ultimo posto dell'asse
 */
public record PhoneHistoryView(PhoneFigure figure, Averages averages, List<Point> points, Range range, Unit unit,
        LocalDate slotFrom, LocalDate slotTo) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public PhoneHistoryView {
        points = points == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(points));
    }

    /** Il riquadro del disegno, in coordinate SVG: gli stessi numeri del trend carichi e del template. */
    private static final double LEFT = 36;
    private static final double RIGHT = 300;
    private static final double TOP = 18;
    private static final double BOTTOM = 92;

    /** Le sette ore della linea tratteggiata del sonno: la soglia sotto cui il coach dice «dorme poco». */
    public static final int SLEEP_GUIDE_MINUTES = 7 * 60;

    /** Il periodo del selettore, con la parola dell'indirizzo ({@code ?vista=m}). */
    public enum Range {
        /** Gli ultimi sette giorni, un punto per giorno. */
        WEEK("s"),
        /** Le ultime quattro settimane, un punto per settimana. */
        MONTH("m"),
        /** Tutto quello che si tiene, a settimane o a mesi. */
        ALL("all");

        private final String code;

        Range(String code) {
            this.code = code;
        }

        /**
         * La parola dell'indirizzo. Non si chiama {@code param()}: dentro a un {@code th:attr} Thymeleaf lavora in modo
         * ristretto e rifiuta ogni espressione che nomina {@code param}, i parametri della richiesta - la pagina si
         * fermava a metà (23/10).
         */
        public String code() {
            return code;
        }

        /** Il periodo di un indirizzo; senza, o con una parola che non è qui, i sette giorni. */
        public static Range ofParam(String param) {
            for (Range range : values()) {
                if (range.code.equals(param)) {
                    return range;
                }
            }
            return WEEK;
        }
    }

    /** Quanto vale un punto. La parola SQL di {@code date_trunc}, scritta qui e non arrivata da fuori. */
    public enum Unit {
        DAY("day"), WEEK("week"), MONTH("month");

        private final String sql;

        Unit(String sql) {
            this.sql = sql;
        }

        public String sql() {
            return sql;
        }
    }

    /**
     * Un punto della curva: un giorno, o la media dei giorni letti di una settimana (da lunedì) o di un mese.
     *
     * @param from   il giorno, o il primo giorno del periodo
     * @param days   quanti giorni hanno una lettura
     * @param value  il numero, o la sua media; minuti per il sonno
     * @param active le calorie attive, o la loro media, solo per le calorie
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
    public static PhoneHistoryView empty(PhoneFigure figure, Range range) {
        return new PhoneHistoryView(figure, null, List.of(), range, Unit.DAY, null, null);
    }

    public boolean hasData() {
        return averages != null;
    }

    /** Due punti fanno una curva; con uno solo la pagina mostra l'elenco e le medie. */
    public boolean hasTrend() {
        return points.size() >= 2;
    }

    public boolean isSleep() {
        return figure == PhoneFigure.SLEEP;
    }

    public boolean byDay() {
        return unit == Unit.DAY;
    }

    // ---------- i numeri come si leggono ----------

    /** «8.607», «2.503» senza unità, «6h 21m»: l'unità la scrive il template, dove serve. */
    public String label(BigDecimal value, Locale locale) {
        if (value == null) {
            return "—";
        }
        return label(value.setScale(0, RoundingMode.HALF_UP).intValue(), locale);
    }

    private String label(int whole, Locale locale) {
        return isSleep() ? hoursAndMinutes(whole) : NumberFormat.getIntegerInstance(locale).format(whole);
    }

    private static String hoursAndMinutes(int minutes) {
        return (minutes / 60) + "h " + String.format(Locale.ROOT, "%02d", minutes % 60) + "m";
    }

    /** Il primo giorno letto, corto: «12/09». Una data, non un istante: nessuna zona da scegliere. */
    public String firstShortLabel() {
        return DateTimeFormatter.ofPattern("dd/MM").format(averages.first());
    }

    /** A day, short: «09/12». */
    public String shortDay(LocalDate day) {
        return DateTimeFormatter.ofPattern("dd/MM").format(day);
    }

    // ---------- la testa della curva ----------

    public Point latest() {
        return points.get(points.size() - 1);
    }

    /** Quanto è cambiato l'ultimo punto rispetto a quello prima, arrotondato come si legge. */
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

    /** Whether the change is coloured good or bad: not on the heart, where the direction is no verdict and one day is noise. */
    public boolean judgesDirection() {
        return figure != PhoneFigure.RESTING && figure != PhoneFigure.HRV;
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
     * Le tre righe dell'asse: il punto più alto, quello più basso e la metà, come nel trend carichi. Sul sonno comprendono
     * le sette ore, o le righe si stringerebbero in un angolo della scala.
     */
    public List<Rule> grid(Locale locale) {
        double[] scale = scale();
        double low = scale[0];
        double high = scale[1];
        double middle = (low + high) / 2;
        return List.of(new Rule(y(high), label((int) Math.round(high), locale)),
                new Rule(y(middle), label((int) Math.round(middle), locale)),
                new Rule(y(low), label((int) Math.round(low), locale)));
    }

    public String path() {
        return SmoothPath.through(dots());
    }

    /**
     * I pallini, al posto della loro data sull'asse: un giorno senza lettura lascia il suo buco, invece di stringere la
     * curva e far sembrare consecutivi due giorni che non lo sono.
     */
    public List<SmoothPath.Point> dots() {
        long span = ChronoUnit.DAYS.between(slotFrom, slotTo);
        List<SmoothPath.Point> out = new ArrayList<>(points.size());
        for (Point point : points) {
            double x = span <= 0 ? (LEFT + RIGHT) / 2
                    : LEFT + (RIGHT - LEFT) * ChronoUnit.DAYS.between(slotFrom, point.from()) / (double) span;
            out.add(new SmoothPath.Point(x, y(point.value().doubleValue())));
        }
        return out;
    }

    /**
     * Quando si accende un pallino mentre la linea si disegna: «lights-0» … «lights-100», a passi di cinque, dalla sua
     * posizione sull'asse (le classi del grafico del peso: la CSP non lascia scrivere un ritardo nello stile).
     */
    public String lightsAt(SmoothPath.Point dot) {
        long step = Math.round((dot.x() - LEFT) / (RIGHT - LEFT) * 20);
        return "lights-" + Math.max(0, Math.min(20, step)) * 5;
    }

    public SmoothPath.Point lastDot() {
        List<SmoothPath.Point> all = dots();
        return all.get(all.size() - 1);
    }

    /** Dove cade la linea delle sette ore, o null: c'è solo sul sonno, e la scala la comprende sempre. */
    public Double guideY() {
        return isSleep() ? y(SLEEP_GUIDE_MINUTES) : null;
    }

    /**
     * Il più basso e il più alto della scala, senza il margine. Mai più stretti di un minimo per numero, e il margine è una
     * parte della scala, non un numero fisso: con due settimane a 2.236 e 2.247 kcal il margine di 50 kcal per parte
     * schiacciava le tre righe dell'asse in pochi punti, e le etichette si leggevano una sopra l'altra (23/10). Il minimo
     * tiene onesta la curva: undici kcal di differenza restano una linea quasi piatta, non una discesa su tutta l'altezza.
     */
    private double[] scale() {
        double low = points.stream().mapToDouble(point -> point.value().doubleValue()).min().orElse(0);
        double high = points.stream().mapToDouble(point -> point.value().doubleValue()).max().orElse(0);
        if (isSleep()) {
            low = Math.min(low, SLEEP_GUIDE_MINUTES);
            high = Math.max(high, SLEEP_GUIDE_MINUTES);
        }
        double least = switch (figure) {
            case STEPS -> 1000;
            case CALORIES -> 200;
            case SLEEP -> 60;
            case RESTING -> 10;
            case HRV -> 20;
        };
        if (high - low < least) {
            double middle = (low + high) / 2;
            low = Math.max(0, middle - least / 2);
            high = low + least;
        }
        return new double[] {low, high};
    }

    /** Dove cade un valore nel riquadro, con un margine sopra e sotto come nel trend carichi. */
    private double y(double value) {
        double[] scale = scale();
        double margin = (scale[1] - scale[0]) * 0.15;
        double low = scale[0] - margin;
        double high = scale[1] + margin;
        return BOTTOM - (BOTTOM - TOP) * (value - low) / (high - low);
    }

    // ---------- l'elenco ----------

    /** I punti dal più recente, che è l'ordine in cui si legge un elenco di date. */
    public List<Point> newestFirst() {
        List<Point> reversed = new ArrayList<>(points);
        Collections.reverse(reversed);
        return reversed;
    }

    /** «ven 23 ott», «19–25 ott», «28 set–4 ott», o «ottobre 2026». */
    public String periodLabel(Point point, Locale locale) {
        return switch (unit) {
            case DAY -> DateTimeFormatter.ofPattern("EEE d MMM", locale).format(point.from());
            case MONTH -> DateTimeFormatter.ofPattern("LLLL yyyy", locale).format(point.from());
            case WEEK -> {
                LocalDate end = point.from().plusDays(6);
                DateTimeFormatter dayAndMonth = DateTimeFormatter.ofPattern("d MMM", locale);
                String from = point.from().getMonth() == end.getMonth()
                        ? String.valueOf(point.from().getDayOfMonth()) : dayAndMonth.format(point.from());
                yield from + "–" + dayAndMonth.format(end);
            }
        };
    }

    /** Le due date sotto la curva: il primo e l'ultimo posto dell'asse. */
    public String spanFromLabel(Locale locale) {
        return spanLabel(slotFrom, locale);
    }

    public String spanToLabel(Locale locale) {
        return spanLabel(slotTo, locale);
    }

    private String spanLabel(LocalDate day, Locale locale) {
        return DateTimeFormatter.ofPattern(unit == Unit.MONTH ? "MMM yyyy" : "d MMM", locale).format(day);
    }
}
