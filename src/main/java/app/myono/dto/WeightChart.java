package app.myono.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import app.myono.util.SmoothPath;

/**
 * Il grafico del peso, con le coordinate già calcolate: la Content-Security-Policy non ammette stile o script in linea,
 * quindi un SVG i cui numeri stanno negli attributi è l'unico disegnabile.
 *
 * <p><b>Dal 22/11 periodi, medie e fascia</b> (Davide, con lo screenshot del suo peso a punte: <i>«bisogna fare una
 * media, perché [con] il totale ci sono troppe rilevazioni [...] poi il grafico diventa brutto»</i>; la regola dei grafici
 * in {@code src/main/resources/CLAUDE.md}, DECISIONI 2026-11-22 (7)). Fino ad allora ogni pesata era un punto alla stessa
 * distanza dalla precedente - cinque giorni vuoti erano uno -, senza media, nelle ultime 40 pesate dei 120 giorni, su un
 * asse fisso di cinque chili sopra e sotto il peso di oggi. Ora:
 * <ul>
 *   <li><b>30 e 90 giorni</b>: la linea è la media delle pesate dei 7 giorni fino a ognuna, la fascia va dalla più bassa
 *       alla più alta degli stessi 7 giorni; a 30 giorni le pesate sono puntini dietro alla linea (a 90 sarebbero una
 *       sessantina: Davide, <i>«il peso solo a 30 giorni»</i>).</li>
 *   <li><b>180 giorni</b>: un punto per settimana, la media delle sue pesate, con la fascia della settimana.</li>
 *   <li><b>Tutto</b>: un punto per mese; con meno di sette mesi di pesate uno per settimana, con meno di un mese e mezzo la
 *       media dei 7 giorni - un grafico di due punti mensili non dice niente.</li>
 * </ul>
 * Ogni punto sta al suo giorno, e l'asse si adatta ai valori del periodo con un'ampiezza di almeno {@link #MIN_SPAN_KG}:
 * mezzo chilo non deve diventare un crollo, che è la ragione per cui l'asse era fisso.
 *
 * @param range     il periodo disegnato
 * @param grain     cosa vuol dire un punto: la media dei 7 giorni, la settimana, il mese
 * @param line      la curva delle medie, vuota con meno di due punti
 * @param band      la fascia, vuota con meno di due punti
 * @param readings  le pesate come puntini: solo a 30 giorni
 * @param last      il punto più recente della linea, acceso; null senza pesate
 * @param grid      le righe dell'asse
 * @param targetY   la riga dell'obiettivo, o null quando l'obiettivo non cade nell'asse
 * @param points    i punti che il dito trova, con quello che il fumetto dice
 * @param from      il primo giorno del disegno, per la data sotto a sinistra
 * @param to        l'ultimo, per la data sotto a destra
 */
public record WeightChart(Range range, Grain grain, String line, String band, List<Dot> readings, Dot last,
        List<Grid> grid, String targetY, List<Point> points, LocalDate from, LocalDate to) {

    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public WeightChart {
        readings = readings == null ? null : java.util.Collections.unmodifiableList(new ArrayList<>(readings));
        grid = grid == null ? null : java.util.Collections.unmodifiableList(new ArrayList<>(grid));
        points = points == null ? null : java.util.Collections.unmodifiableList(new ArrayList<>(points));
    }

    /** The drawing's own coordinate space. Wider than tall, like the card it sits in. */
    private static final int WIDTH = 320;
    private static final int HEIGHT = 140;
    /** Room on the left for the axis figures, and air at top and bottom for the dots. */
    private static final double LEFT = 34;
    private static final double RIGHT = WIDTH - 8;
    private static final double TOP = 12;
    private static final double BOTTOM = HEIGHT - 22;

    /** I giorni della media che fa la linea a 30 e 90 giorni. */
    public static final int MEAN_DAYS = 7;
    /** L'asse non è mai più stretto di così: con due pesate a mezzo chilo l'una dall'altra il disegno resta piatto. */
    public static final BigDecimal MIN_SPAN_KG = new BigDecimal("8");
    /** L'obiettivo entra nell'asse se dista al più tanto dai valori del periodo; più lontano lo dice la frase sopra. */
    public static final BigDecimal TARGET_REACH_KG = new BigDecimal("4");
    /** «Tutto» guarda al più dieci anni: una finestra, non una lettura senza fine. */
    public static final int ALL_DAYS = 3650;

    /** I periodi, nell'ordine dei pulsanti. */
    public enum Range {
        D30("30", 30), D90("90", 90), D180("180", 180), ALL("all", ALL_DAYS);

        private final String code;
        private final int days;

        Range(String code, int days) {
            this.code = code;
            this.days = days;
        }

        /** Il valore di {@code ?periodo=} e la fine della chiave del suo nome ({@code weight.range.30}). */
        public String code() {
            return code;
        }

        public int days() {
            return days;
        }

        /** Il periodo chiesto, e 30 giorni per tutto quello che non lo è. */
        public static Range from(String code) {
            for (Range range : values()) {
                if (range.code.equals(code)) {
                    return range;
                }
            }
            return D30;
        }

        /** Il primo giorno da leggere: a 30 e 90 sei giorni prima, per la media del primo giorno disegnato. */
        public LocalDate readFrom(LocalDate today) {
            int back = this == D30 || this == D90 ? days + MEAN_DAYS - 1 : days;
            return today.minusDays(back - 1L);
        }
    }

    /** Cosa vuol dire un punto della linea. */
    public enum Grain { MEAN7, WEEK, MONTH }

    /** Un puntino: una pesata, o l'ultimo punto della linea. */
    public record Dot(String cx, String cy, String lightsAt) {}

    /** One horizontal rule of the axis, and the kilogrammes it marks. */
    public record Grid(BigDecimal kg, String y) {

        /** Written the way distances are written everywhere else here: one decimal, none if whole. */
        public String kgLabel(Locale locale) {
            return PlannedSessionView.kilometres(kg, locale);
        }
    }

    /**
     * Un punto per il dito: dove sta, e i numeri che il fumetto scrive. Le parole le scrive il template, nella lingua di
     * chi guarda.
     *
     * @param day     il giorno che il fumetto dice: quello della pesata, il primo giorno della settimana (il punto sta a
 *                metà dei suoi sette giorni), o un giorno del mese, che si scrive come mese
     * @param reading la pesata di quel giorno (null per una settimana o un mese)
     * @param mean    la media: dei 7 giorni, della settimana o del mese
     * @param low     la più bassa dello stesso periodo
     * @param high    la più alta
     * @param count   quante pesate
     */
    public record Point(String x, String y, LocalDate day, BigDecimal reading, BigDecimal mean, BigDecimal low,
            BigDecimal high, int count) {}

    /** Le pesate di un periodo, per costruire il disegno. */
    public record Reading(LocalDate day, BigDecimal kg) {}

    public boolean isEmpty() {
        return points.isEmpty();
    }

    public boolean hasTarget() {
        return targetY != null;
    }

    /** The viewBox, so the template names no number of its own. */
    public String viewBox() {
        return "0 0 " + WIDTH + " " + HEIGHT;
    }

    public String gridLeft() {
        return coordinate(LEFT);
    }

    public String gridRight() {
        return coordinate(RIGHT);
    }

    /** Dove si appoggiano la riga del dito: in cima e in fondo al disegno. */
    public String guideTop() {
        return coordinate(TOP - 6);
    }

    public String guideBottom() {
        return coordinate(BOTTOM);
    }

    /**
     * Il disegno di un periodo.
     *
     * @param range    il periodo
     * @param readings le pesate lette per quel periodo ({@link Range#readFrom}), in qualunque ordine
     * @param targetKg l'obiettivo, o null
     * @param today    il giorno dell'atleta
     */
    public static WeightChart of(Range range, List<Reading> readings, BigDecimal targetKg, LocalDate today) {
        List<Reading> sorted = readings == null ? List.of() : readings.stream()
                .filter(r -> r != null && r.day() != null && r.kg() != null && !r.day().isAfter(today))
                .sorted(java.util.Comparator.comparing(Reading::day)).toList();
        LocalDate windowFrom = range == Range.ALL ? null : today.minusDays(range.days() - 1L);
        List<Reading> shown = windowFrom == null ? sorted
                : sorted.stream().filter(r -> !r.day().isBefore(windowFrom)).toList();
        if (shown.isEmpty()) {
            return new WeightChart(range, Grain.MEAN7, "", "", List.of(), null, List.of(), null, List.of(), today, today);
        }

        Grain grain = grainOf(range, shown);
        List<Mean> means = switch (grain) {
            case MEAN7 -> rolling(sorted, shown);
            // Le settimane finiscono oggi: quella di oggi e dei sei giorni prima, poi le sette prima ancora.
            case WEEK -> weeks(shown, today, windowFrom);
            case MONTH -> buckets(shown, r -> YearMonth.from(r.day()).getYear() * 12L + YearMonth.from(r.day()).getMonthValue());
        };

        LocalDate from = windowFrom != null ? windowFrom : grain == Grain.MEAN7 ? shown.get(0).day() : means.get(0).day();
        LocalDate to = windowFrom != null ? today : grain == Grain.MEAN7 ? shown.get(shown.size() - 1).day()
                : means.get(means.size() - 1).day();
        if (!to.isAfter(from)) {
            from = to.minusDays(1);
        }

        // L'asse: i valori del periodo (la fascia, e a 30 giorni le pesate), l'obiettivo se è vicino, mai meno di otto chili.
        BigDecimal lo = means.stream().map(Mean::low).min(BigDecimal::compareTo).orElseThrow();
        BigDecimal hi = means.stream().map(Mean::high).max(BigDecimal::compareTo).orElseThrow();
        if (targetKg != null && targetKg.compareTo(lo.subtract(TARGET_REACH_KG)) >= 0
                && targetKg.compareTo(hi.add(TARGET_REACH_KG)) <= 0) {
            lo = lo.min(targetKg);
            hi = hi.max(targetKg);
        }
        Axis axis = Axis.around(lo, hi);

        LocalDate start = from;
        long span = ChronoUnit.DAYS.between(from, to);
        java.util.function.Function<LocalDate, Double> xOf = day ->
                LEFT + (RIGHT - LEFT) * ChronoUnit.DAYS.between(start, day) / (double) span;

        List<SmoothPath.Point> line = new ArrayList<>();
        List<SmoothPath.Point> upper = new ArrayList<>();
        List<SmoothPath.Point> lower = new ArrayList<>();
        List<Point> points = new ArrayList<>();
        for (Mean mean : means) {
            double x = xOf.apply(mean.day());
            line.add(new SmoothPath.Point(x, axis.y(mean.mean())));
            upper.add(new SmoothPath.Point(x, axis.y(mean.high())));
            lower.add(new SmoothPath.Point(x, axis.y(mean.low())));
            // A 30 giorni il dito trova la pesata, che è il puntino; altrove la linea.
            double y = range == Range.D30 && mean.reading() != null ? axis.y(mean.reading()) : axis.y(mean.mean());
            points.add(new Point(coordinate(x), coordinate(y), mean.said(), mean.reading(), round(mean.mean()),
                    mean.low(), mean.high(), mean.count()));
        }

        List<Dot> dots = new ArrayList<>();
        if (range == Range.D30) {
            for (int i = 0; i < shown.size(); i++) {
                Reading r = shown.get(i);
                dots.add(new Dot(coordinate(xOf.apply(r.day())), coordinate(axis.y(r.kg())), lightsAt(i, shown.size())));
            }
        }
        Mean newest = means.get(means.size() - 1);
        Dot last = new Dot(coordinate(xOf.apply(newest.day())), coordinate(axis.y(newest.mean())), "lights-100");

        String targetY = targetKg != null && axis.holds(targetKg) ? coordinate(axis.y(targetKg)) : null;
        return new WeightChart(range, grain, SmoothPath.through(line), SmoothPath.band(upper, lower), dots, last,
                axis.grid(), targetY, points, from, to);
    }

    /** «Tutto» con poche pesate non si raggruppa per mese: due punti mensili non dicono niente. */
    private static Grain grainOf(Range range, List<Reading> shown) {
        return switch (range) {
            case D30, D90 -> Grain.MEAN7;
            case D180 -> Grain.WEEK;
            case ALL -> {
                long days = ChronoUnit.DAYS.between(shown.get(0).day(), shown.get(shown.size() - 1).day());
                yield days <= 45 ? Grain.MEAN7 : days <= 210 ? Grain.WEEK : Grain.MONTH;
            }
        };
    }

    /**
     * Una media della linea: il giorno dove sta, la media, la più bassa, la più alta, quante, la pesata del giorno, e il
     * giorno che il fumetto dice - per una settimana il suo primo, mentre il punto sta a metà.
     */
    private record Mean(LocalDate day, BigDecimal mean, BigDecimal low, BigDecimal high, int count, BigDecimal reading,
            LocalDate said) {

        Mean(LocalDate day, BigDecimal mean, BigDecimal low, BigDecimal high, int count, BigDecimal reading) {
            this(day, mean, low, high, count, reading, day);
        }
    }

    /** Per ogni pesata del periodo, le pesate dei 7 giorni fino a lei - anche quelle prima del periodo, lette apposta. */
    private static List<Mean> rolling(List<Reading> all, List<Reading> shown) {
        List<Mean> means = new ArrayList<>();
        for (Reading r : shown) {
            LocalDate first = r.day().minusDays(MEAN_DAYS - 1L);
            List<BigDecimal> week = all.stream()
                    .filter(o -> !o.day().isBefore(first) && !o.day().isAfter(r.day()))
                    .map(Reading::kg).toList();
            means.add(new Mean(r.day(), average(week), min(week), max(week), week.size(), r.kg()));
        }
        return means;
    }

    /**
     * Le pesate a settimane che finiscono oggi: quella di oggi e dei sei giorni prima, poi le sette prima ancora. Ogni
     * settimana sta a metà dei suoi sette giorni e il fumetto la dice dal primo, o dal primo del periodo se il periodo la
     * taglia (revisione del 22/11: stava al giorno medio delle pesate, e «settimana del 16 nov» era una settimana iniziata
     * il 10). Con la stessa x per tutte le settimane, il punto acceso sta sulla linea.
     */
    private static List<Mean> weeks(List<Reading> shown, LocalDate today, LocalDate windowFrom) {
        Map<Long, List<Reading>> groups = new LinkedHashMap<>();
        for (Reading r : shown) {
            groups.computeIfAbsent(ChronoUnit.DAYS.between(r.day(), today) / 7, k -> new ArrayList<>()).add(r);
        }
        List<Mean> means = new ArrayList<>();
        groups.forEach((week, group) -> {
            LocalDate last = today.minusDays(7 * week);
            LocalDate first = last.minusDays(6);
            if (windowFrom != null && first.isBefore(windowFrom)) {
                first = windowFrom;
            }
            List<BigDecimal> kilos = group.stream().map(Reading::kg).toList();
            means.add(new Mean(last.minusDays(3), average(kilos), min(kilos), max(kilos), kilos.size(), null, first));
        });
        return means;
    }

    /** Le pesate a mesi: ogni mese al giorno medio delle sue pesate, e il fumetto dice il mese. */
    private static List<Mean> buckets(List<Reading> shown, java.util.function.ToLongFunction<Reading> keyOf) {
        Map<Long, List<Reading>> groups = new LinkedHashMap<>();
        for (Reading r : shown) {
            groups.computeIfAbsent(keyOf.applyAsLong(r), k -> new ArrayList<>()).add(r);
        }
        List<Mean> means = new ArrayList<>();
        for (List<Reading> group : groups.values()) {
            List<BigDecimal> kilos = group.stream().map(Reading::kg).toList();
            long middle = Math.round(group.stream().mapToLong(r -> r.day().toEpochDay()).average().orElseThrow());
            means.add(new Mean(LocalDate.ofEpochDay(middle), average(kilos), min(kilos), max(kilos), kilos.size(), null));
        }
        return means;
    }

    /** L'asse: dal basso in alto, con una riga ogni {@code step} chili. */
    private record Axis(BigDecimal bottom, BigDecimal top, BigDecimal step) {

        static Axis around(BigDecimal lo, BigDecimal hi) {
            BigDecimal span = hi.subtract(lo);
            if (span.compareTo(MIN_SPAN_KG) < 0) {
                BigDecimal pad = MIN_SPAN_KG.subtract(span).divide(BigDecimal.TWO, 2, RoundingMode.HALF_UP);
                lo = lo.subtract(pad);
                hi = hi.add(pad);
                span = MIN_SPAN_KG;
            }
            BigDecimal step = span.compareTo(new BigDecimal("12")) <= 0 ? BigDecimal.TWO
                    : span.compareTo(new BigDecimal("24")) <= 0 ? new BigDecimal("4") : BigDecimal.TEN;
            // Mezzo chilo d'aria sopra e sotto, poi al multiplo del passo.
            BigDecimal bottom = lo.subtract(new BigDecimal("0.5")).divide(step, 0, RoundingMode.FLOOR).multiply(step);
            BigDecimal top = hi.add(new BigDecimal("0.5")).divide(step, 0, RoundingMode.CEILING).multiply(step);
            return new Axis(bottom, top, step);
        }

        double y(BigDecimal kg) {
            double low = bottom.doubleValue();
            double share = (kg.doubleValue() - low) / (top.doubleValue() - low);
            return BOTTOM - (BOTTOM - TOP) * Math.max(0, Math.min(1, share));
        }

        boolean holds(BigDecimal kg) {
            return kg.compareTo(bottom) >= 0 && kg.compareTo(top) <= 0;
        }

        List<Grid> grid() {
            List<Grid> rules = new ArrayList<>();
            for (BigDecimal kg = top; kg.compareTo(bottom) >= 0; kg = kg.subtract(step)) {
                rules.add(new Grid(kg.stripTrailingZeros(), coordinate(y(kg))));
            }
            return rules;
        }
    }

    private static BigDecimal average(List<BigDecimal> kilos) {
        return kilos.stream().reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(kilos.size()), 3, RoundingMode.HALF_UP);
    }

    private static BigDecimal min(List<BigDecimal> kilos) {
        return kilos.stream().min(BigDecimal::compareTo).orElseThrow();
    }

    private static BigDecimal max(List<BigDecimal> kilos) {
        return kilos.stream().max(BigDecimal::compareTo).orElseThrow();
    }

    /** Una cifra decimale, come si scrive un peso. */
    private static BigDecimal round(BigDecimal kg) {
        return kg.setScale(1, RoundingMode.HALF_UP);
    }

    /**
     * The class that says when this dot lights up, in twentieths of the line's run: a delay per dot cannot be a style
     * attribute (CSP), so it is a class, and the stylesheet holds twenty-one of them.
     */
    private static String lightsAt(int index, int count) {
        int percent = count <= 1 ? 0 : (int) Math.round(index * 100.0 / (count - 1));
        return "lights-" + (Math.round(percent / 5.0) * 5);
    }

    /** Two decimals is plenty for a 320-unit box, and the root locale keeps the dot a dot. */
    private static String coordinate(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }
}
