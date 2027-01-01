package app.myono.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import app.myono.dto.PhoneHistoryView.Range;
import app.myono.dto.PhoneHistoryView.Unit;
import app.myono.util.SmoothPath;

/**
 * Lo storico dell'alimentazione nel foglio di «Dettagli alimentazione» (Luca, 30/10, dal mock approvato: «un grafico con
 * storico dei macro assunti, con i loro rispettivi colori», S, M, All). <b>Dal 02/12 un grafico solo</b> (Luca: <i>«sposta le
 * calorie nello stesso grafico del macro con 5 bottoni: all, proteine, carboidrati, grassi, kcal»</i>): i tre macro in grammi
 * sulla scala di sinistra, le calorie sulla scala di destra in migliaia, tutte e quattro le curve sempre disegnate; quale si
 * accende lo sceglie la pagina, senza chiederlo al server (DECISIONI 2026-12-02 (6)).
 *
 * <p>Gli stessi periodi della pagina dell'andamento del telefono ({@link Range}, {@link Unit}): S gli ultimi sette giorni
 * uno per uno, M le ultime quattro settimane con la media al giorno di ognuna, All tutto, a settimane o a mesi. Oggi resta
 * fuori: è ancora in corso. <b>Niente obiettivi</b>, come nella tabella di prima: quelli di oggi non sono quelli di un mese
 * fa (dal 01/01 la pagina li mette accanto alle medie, e dice «di oggi»). Una media conta solo i giorni con pasti.
 *
 * @param slotFrom il primo giorno dell'asse
 * @param slotTo   l'ultimo punto dell'asse: il giorno, o il primo giorno della settimana o del mese
 * @param points   i giorni con pasti, o le medie dei periodi, dal più vecchio
 */
public record NutritionTrendView(Range range, Unit unit, LocalDate slotFrom, LocalDate slotTo,
        List<Point> points) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public NutritionTrendView {
        points = points == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(points));
    }

    private static final double LEFT = 36;
    private static final double RIGHT = 300;
    private static final double TOP = 10;
    private static final double BOTTOM = 118;

    /** Quante etichette sull'asse di «All» al più: a 360 punti di più si toccano. */
    private static final int MOST_TICKS = 6;

    /** Gli intervalli fra le righe dell'asse: cinque righe, le stesse per i grammi e per le calorie. */
    private static final int INTERVALS = 4;

    /** I passi dei grammi: il primo che con {@value #INTERVALS} intervalli arriva sopra il punto più alto. */
    private static final int[] GRAM_STEPS = {25, 50, 100, 150, 200, 250, 300, 400, 500};

    /**
     * Un punto: un giorno con pasti, o la media al giorno dei giorni con pasti di una settimana o di un mese.
     *
     * @param days quanti giorni con pasti ci sono dentro
     */
    public record Point(LocalDate from, int days, BigDecimal kcal, BigDecimal carbs, BigDecimal protein, BigDecimal fat) {

        public int kcalRounded() {
            return rounded(kcal);
        }

        public int carbsRounded() {
            return rounded(carbs);
        }

        public int proteinRounded() {
            return rounded(protein);
        }

        public int fatRounded() {
            return rounded(fat);
        }
    }

    /** Una riga dell'elenco sotto il grafico: il giorno o il periodo, e il suo punto, o null per un giorno senza pasti. */
    public record Row(LocalDate from, Point point) {

        public boolean isEmpty() {
            return point == null;
        }
    }

    /**
     * Una riga dell'asse: dove cade, i grammi a sinistra e le calorie a destra («1k»; vuota sullo zero, che sta già a sinistra:
     * Luca, 02/12, «Scala a dx calorie metti 1k, 2k, 3k, 4k»).
     */
    public record Rule(double y, String label, String kcal) {
    }

    /** Un'etichetta sotto la curva: dove cade e il giorno o il periodo che nomina. */
    public record Tick(double x, LocalDate from) {
    }

    public static NutritionTrendView empty(Range range, LocalDate until) {
        return new NutritionTrendView(range, Unit.DAY, until.minusDays(7), until.minusDays(1), List.of());
    }

    public boolean hasData() {
        return !points.isEmpty();
    }

    /** Una curva serve due punti: con uno solo si vede il pallino. */
    public boolean hasCurve() {
        return points.size() >= 2;
    }

    // ---------- le medie in cima ----------

    /** Le calorie al giorno del periodo: la media dei giorni con pasti, non dei punti. */
    public int averageKcal() {
        return average(Point::kcal);
    }

    public int averageCarbs() {
        return average(Point::carbs);
    }

    public int averageProtein() {
        return average(Point::protein);
    }

    public int averageFat() {
        return average(Point::fat);
    }

    /** La media al giorno di {@code protein}, {@code carbs} o {@code fat}: la frase sopra il grafico col suo bottone scelto. */
    public int averageOf(String which) {
        return average(valueOf(which));
    }

    private int average(Function<Point, BigDecimal> what) {
        int days = points.stream().mapToInt(Point::days).sum();
        if (days == 0) {
            return 0;
        }
        BigDecimal sum = points.stream().map(p -> what.apply(p).multiply(BigDecimal.valueOf(p.days())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return sum.divide(BigDecimal.valueOf(days), 0, RoundingMode.HALF_UP).intValue();
    }

    /** Il giorno o il periodo con più calorie, per la casella «Più alta». */
    public Point highest() {
        return points.stream().max(Comparator.comparing(Point::kcal)).orElse(null);
    }

    /** Quello con meno, per «Più bassa». */
    public Point lowest() {
        return points.stream().min(Comparator.comparing(Point::kcal)).orElse(null);
    }

    // ---------- il disegno ----------

    /**
     * Il passo dei grammi, sopra il macro più alto del periodo. Da zero: due giorni a 180 e 220 g restano vicini, non una salita
     * su tutta l'altezza.
     */
    private int gramStep() {
        int most = points.stream().flatMap(p -> java.util.stream.Stream.of(p.carbs(), p.protein(), p.fat()))
                .mapToInt(NutritionTrendView::rounded).max().orElse(0);
        for (int step : GRAM_STEPS) {
            if (step * INTERVALS >= most) {
                return step;
            }
        }
        return (most + INTERVALS * 100 - 1) / (INTERVALS * 100) * 100;
    }

    /** Il passo delle calorie, a migliaia: 1k fino a 4000 al giorno, poi 2k, 3k. */
    private int kcalStep() {
        int most = points.stream().mapToInt(Point::kcalRounded).max().orElse(0);
        return Math.max(1, (most + INTERVALS * 1000 - 1) / (INTERVALS * 1000)) * 1000;
    }

    /** Le cinque righe dell'asse, da zero alla cima: i grammi a sinistra, le calorie a destra. */
    public List<Rule> grid() {
        int grams = gramStep();
        int kcal = kcalStep();
        List<Rule> rules = new ArrayList<>();
        for (int i = 0; i <= INTERVALS; i++) {
            rules.add(new Rule(BOTTOM - (BOTTOM - TOP) * i / INTERVALS, String.valueOf(i * grams),
                    i == 0 ? "" : i * kcal / 1000 + "k"));
        }
        return rules;
    }

    private double y(double value, int step) {
        return BOTTOM - (BOTTOM - TOP) * value / (step * (double) INTERVALS);
    }

    private double x(LocalDate day) {
        long span = ChronoUnit.DAYS.between(slotFrom, slotTo);
        return span <= 0 ? (LEFT + RIGHT) / 2 : LEFT + (RIGHT - LEFT) * ChronoUnit.DAYS.between(slotFrom, day) / (double) span;
    }

    /** I pallini di una curva, al posto della loro data: un giorno senza pasti lascia il suo buco sull'asse. */
    public List<SmoothPath.Point> dots(String which) {
        Function<Point, BigDecimal> value = valueOf(which);
        int step = "kcal".equals(which) ? kcalStep() : gramStep();
        return points.stream().map(p -> new SmoothPath.Point(x(p.from()), y(value.apply(p).doubleValue(), step))).toList();
    }

    /**
     * Quando si accende un pallino mentre la curva si disegna: «lights-0» … «lights-100», a passi di cinque, dalla sua posizione
     * sull'asse - le classi del grafico del peso e di quello del telefono, perché la CSP non lascia scrivere un ritardo nello stile.
     */
    public String lightsAt(SmoothPath.Point dot) {
        long step = Math.round((dot.x() - LEFT) / (RIGHT - LEFT) * 20);
        return "lights-" + Math.max(0, Math.min(20, step)) * 5;
    }

    /**
     * La curva: {@code carbs}, {@code protein}, {@code fat} o {@code kcal}. Tangente, da {@link SmoothPath}: passa da ogni punto
     * senza superarlo (Luca, 02/12: «I grafici devono sempre mantenere andamento tangenziale»).
     */
    public String path(String which) {
        return SmoothPath.through(dots(which));
    }

    private static Function<Point, BigDecimal> valueOf(String which) {
        return switch (which) {
            case "carbs" -> Point::carbs;
            case "protein" -> Point::protein;
            case "fat" -> Point::fat;
            default -> Point::kcal;
        };
    }

    /**
     * Le etichette sotto la curva: tutti i giorni di S e le quattro settimane di M; di All al più {@value #MOST_TICKS},
     * distribuite, con la prima e l'ultima.
     */
    public List<Tick> ticks() {
        List<LocalDate> slots = new ArrayList<>();
        if (range == Range.WEEK) {
            for (LocalDate day = slotFrom; !day.isAfter(slotTo); day = day.plusDays(1)) {
                slots.add(day);
            }
        } else if (range == Range.MONTH) {
            for (LocalDate week = slotFrom; !week.isAfter(slotTo); week = week.plusWeeks(1)) {
                slots.add(week);
            }
        } else {
            points.forEach(p -> slots.add(p.from()));
        }
        if (range == Range.ALL && slots.size() > MOST_TICKS) {
            List<LocalDate> some = new ArrayList<>();
            for (int i = 0; i < MOST_TICKS; i++) {
                some.add(slots.get((int) Math.round(i * (slots.size() - 1) / (double) (MOST_TICKS - 1))));
            }
            slots.clear();
            slots.addAll(some.stream().distinct().toList());
        }
        return slots.stream().map(day -> new Tick(x(day), day)).toList();
    }

    /** Come si scrive un'etichetta dell'asse: il giorno della settimana, il giorno del mese, il mese. */
    public String tickPattern() {
        return range == Range.WEEK ? "EEE" : unit == Unit.MONTH ? "MMM" : "d MMM";
    }

    // ---------- l'elenco ----------

    /** Le righe, dal più recente: in S tutti e sette i giorni, anche quelli senza pasti, che lo dicono. */
    public List<Row> rows() {
        List<Row> rows = new ArrayList<>();
        if (range == Range.WEEK) {
            Map<LocalDate, Point> byDay = points.stream().collect(Collectors.toMap(Point::from, p -> p));
            for (LocalDate day = slotTo; !day.isBefore(slotFrom); day = day.minusDays(1)) {
                rows.add(new Row(day, byDay.get(day)));
            }
            return rows;
        }
        for (int i = points.size() - 1; i >= 0; i--) {
            rows.add(new Row(points.get(i).from(), points.get(i)));
        }
        return rows;
    }

    /** Come si scrive il giorno o il periodo di una riga. */
    public String rowPattern() {
        return range == Range.WEEK ? "EEE dd/MM" : unit == Unit.MONTH ? "MMM yyyy" : "d MMM";
    }

    /** Se le righe sono medie al giorno: in M e All sì, e il titolo lo dice. */
    public boolean rowsAreAverages() {
        return range != Range.WEEK;
    }

    private static int rounded(BigDecimal value) {
        return value == null ? 0 : value.setScale(0, RoundingMode.HALF_UP).intValue();
    }
}
