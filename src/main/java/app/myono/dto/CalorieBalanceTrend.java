package app.myono.dto;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import app.myono.dto.PhoneHistoryView.Range;
import app.myono.dto.PhoneHistoryView.Unit;
import app.myono.util.SmoothPath;

/**
 * Il grafico «Deficit e surplus» dello storico dell'alimentazione (Luca, 01/12, dal mock approvato: <i>«un grafico di
 * andamento deficit surplus, con una riga tratteggiata grigia che indica il target (che segue sui andamento se varia il
 * target) e linea che sta sopra o sotto in base a surplus o deficit»</i>).
 *
 * <p>Ogni punto mette le calorie assunte contro quelle che quel giorno si potevano mangiare: l'obiettivo, più le attive oltre il
 * movimento che contiene già ({@link CalorieBalance}, dal 30/12); obiettivo e attive sono tenuti da V271 a partire dal 01/12. <b>Conta solo un giorno con dei pasti e con un obiettivo</b>: un giorno senza pasti non è un
 * deficit, è un giorno non registrato (la regola dello storico, {@code NutritionHistoryRepository}). <b>Oggi c'è</b>, ed è
 * l'ultimo punto: è in corso, ma il grafico parte da oggi e senza oggi sarebbe vuoto fino a domani - lo storico delle
 * calorie, che parte dal primo pasto, oggi lo lascia fuori.
 *
 * <p>I periodi sono quelli dello storico: S gli ultimi sette giorni uno per uno, M le ultime quattro settimane con la media al
 * giorno di ognuna, Tutto a settimane o a mesi (la regola dei grafici: un periodo lungo disegna le medie).
 *
 * @param slotFrom il primo giorno dell'asse
 * @param slotTo   l'ultimo punto dell'asse: il giorno, o il primo giorno della settimana o del mese
 * @param today    il giorno alimentare di adesso, per segnare il suo punto
 * @param points   i giorni contati, o le medie dei periodi, dal più vecchio
 */
public record CalorieBalanceTrend(Range range, Unit unit, LocalDate slotFrom, LocalDate slotTo, LocalDate today,
        List<Point> points) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public CalorieBalanceTrend {
        points = points == null ? null : java.util.Collections.unmodifiableList(new ArrayList<>(points));
    }

    private static final double LEFT = 36;
    private static final double RIGHT = 300;
    private static final double TOP = 10;
    private static final double BOTTOM = 118;
    /** Quante etichette sull'asse di «Tutto» al più: a 360 punti di più si toccano. */
    private static final int MOST_TICKS = 6;

    /**
     * Un punto: un giorno, o la media al giorno dei giorni contati di una settimana o di un mese.
     *
     * @param days         quanti giorni contati ci sono dentro
     * @param eatenKcal      le calorie assunte, in media
     * @param targetKcal   quelle che si potevano mangiare, in media
     * @param deficitDays  quanti di quei giorni sono sotto l'obiettivo (o proprio sopra)
     */
    public record Point(LocalDate from, int days, int eatenKcal, int targetKcal, int deficitDays) {

        /** Quanto sopra (positivo) o sotto (negativo) l'obiettivo. */
        public int gapKcal() {
            return eatenKcal - targetKcal;
        }

        public boolean surplus() {
            return eatenKcal > targetKcal;
        }
    }

    /** Una riga dell'asse delle calorie. */
    public record Rule(double y, int kcal) {
    }

    /** Un'etichetta sotto il grafico. */
    public record Tick(double x, LocalDate from, boolean today) {
    }

    /** Un pallino, con il suo lato. */
    public record Dot(double x, double y, boolean surplus, boolean today, String lights) {
    }

    public static CalorieBalanceTrend empty(Range range, LocalDate today) {
        return new CalorieBalanceTrend(range, Unit.DAY, today.minusDays(6), today, today, List.of());
    }

    public boolean hasData() {
        return !points.isEmpty();
    }

    // ---------- le due caselle ----------

    /** Quanto sopra o sotto l'obiettivo, in media al giorno sui giorni contati: negativo è un deficit. */
    public int averageGap() {
        int days = countedDays();
        if (days == 0) {
            return 0;
        }
        long sum = points.stream().mapToLong(p -> (long) p.gapKcal() * p.days()).sum();
        return (int) Math.round(sum / (double) days);
    }

    /** {@link #averageGap()} senza il segno, per la casella. */
    public int averageGapKcal() {
        return Math.abs(averageGap());
    }

    public boolean averageIsSurplus() {
        return averageGap() > 0;
    }

    public int countedDays() {
        return points.stream().mapToInt(Point::days).sum();
    }

    public int deficitDays() {
        return points.stream().mapToInt(Point::deficitDays).sum();
    }

    public int surplusDays() {
        return countedDays() - deficitDays();
    }

    // ---------- il disegno ----------

    /** Il fondo e la cima dell'asse, a mezze migliaia, attorno ai valori del periodo (la regola: l'asse si adatta). */
    private int low() {
        int least = points.stream().mapToInt(p -> Math.min(p.eatenKcal(), p.targetKcal())).min().orElse(2000);
        return Math.floorDiv(least - 100, 500) * 500;
    }

    private int high() {
        int most = points.stream().mapToInt(p -> Math.max(p.eatenKcal(), p.targetKcal())).max().orElse(2500);
        return Math.max(low() + 500, Math.floorDiv(most + 100 + 499, 500) * 500);
    }

    private int step() {
        return high() - low() > 2000 ? 1000 : 500;
    }

    /** Le righe dell'asse, dal fondo alla cima. */
    public List<Rule> grid() {
        List<Rule> rules = new ArrayList<>();
        int step = step();
        for (int value = Math.floorDiv(low() + step - 1, step) * step; value <= high(); value += step) {
            rules.add(new Rule(y(value), value));
        }
        return rules;
    }

    private double y(double kcal) {
        return BOTTOM - (BOTTOM - TOP) * (kcal - low()) / (high() - low());
    }

    private double x(LocalDate day) {
        long span = ChronoUnit.DAYS.between(slotFrom, slotTo);
        return span <= 0 ? (LEFT + RIGHT) / 2 : LEFT + (RIGHT - LEFT) * ChronoUnit.DAYS.between(slotFrom, day) / (double) span;
    }

    private boolean isToday(Point point) {
        return unit == Unit.DAY && point.from().equals(today);
    }

    /** I pallini delle calorie assunte, al loro giorno: un giorno non contato lascia il suo buco sull'asse. */
    public List<Dot> dots() {
        return points.stream().map(p -> {
            double x = x(p.from());
            long step = Math.round((x - LEFT) / (RIGHT - LEFT) * 20);
            return new Dot(x, y(p.eatenKcal()), p.surplus(), isToday(p), "lights-" + Math.max(0, Math.min(20, step)) * 5);
        }).toList();
    }

    /** La linea delle calorie assunte: una curva che non inventa ({@link SmoothPath}). */
    public String path() {
        return SmoothPath.through(points.stream().map(p -> new SmoothPath.Point(x(p.from()), y(p.eatenKcal()))).toList());
    }

    /**
     * La linea dell'obiettivo, a gradini: piatta su ogni punto e un salto a metà strada fra due punti con obiettivi diversi -
     * l'obiettivo cambia da un giorno all'altro, non scivola. Con un punto solo, un trattino attorno a lui.
     */
    public String targetLine() {
        if (points.isEmpty()) {
            return "";
        }
        StringBuilder line = new StringBuilder();
        Point first = points.get(0);
        double x0 = x(first.from());
        if (points.size() == 1) {
            return "M" + fmt(x0 - 12) + " " + fmt(y(first.targetKcal())) + " L" + fmt(x0 + 12) + " " + fmt(y(first.targetKcal()));
        }
        line.append('M').append(fmt(x0)).append(' ').append(fmt(y(first.targetKcal())));
        for (int i = 1; i < points.size(); i++) {
            Point before = points.get(i - 1);
            Point now = points.get(i);
            double xNow = x(now.from());
            double mid = (x(before.from()) + xNow) / 2;
            line.append(" L").append(fmt(mid)).append(' ').append(fmt(y(before.targetKcal())));
            line.append(" L").append(fmt(mid)).append(' ').append(fmt(y(now.targetKcal())));
            line.append(" L").append(fmt(xNow)).append(' ').append(fmt(y(now.targetKcal())));
        }
        return line.toString();
    }

    /**
     * Il campo fra la curva e l'obiettivo: la curva da sinistra a destra, poi l'obiettivo all'indietro. Il foglio lo colora
     * due volte, tagliato sopra l'obiettivo (il surplus, arancione) e sotto (il deficit, azzurro), con {@link #aboveTarget()}
     * e {@link #belowTarget()}.
     */
    public String area() {
        if (points.size() < 2) {
            return "";
        }
        String curve = path();
        List<double[]> back = targetCorners();
        StringBuilder area = new StringBuilder(curve);
        for (int i = back.size() - 1; i >= 0; i--) {
            area.append(" L").append(fmt(back.get(i)[0])).append(' ').append(fmt(back.get(i)[1]));
        }
        return area.append(" Z").toString();
    }

    /** Il ritaglio sopra la linea dell'obiettivo: dall'alto fino a lei. */
    public String aboveTarget() {
        return clip(TOP - 20);
    }

    /** Il ritaglio sotto la linea dell'obiettivo: da lei fino in fondo. */
    public String belowTarget() {
        return clip(BOTTOM + 20);
    }

    private String clip(double edge) {
        List<double[]> corners = targetCorners();
        if (corners.isEmpty()) {
            return "";
        }
        StringBuilder clip = new StringBuilder("M").append(fmt(corners.get(0)[0])).append(' ').append(fmt(edge));
        for (double[] corner : corners) {
            clip.append(" L").append(fmt(corner[0])).append(' ').append(fmt(corner[1]));
        }
        clip.append(" L").append(fmt(corners.get(corners.size() - 1)[0])).append(' ').append(fmt(edge)).append(" Z");
        return clip.toString();
    }

    /** Gli spigoli della linea dell'obiettivo, da sinistra. */
    private List<double[]> targetCorners() {
        List<double[]> corners = new ArrayList<>();
        for (int i = 0; i < points.size(); i++) {
            Point now = points.get(i);
            double xNow = x(now.from());
            if (i > 0) {
                Point before = points.get(i - 1);
                double mid = (x(before.from()) + xNow) / 2;
                corners.add(new double[] {mid, y(before.targetKcal())});
                corners.add(new double[] {mid, y(now.targetKcal())});
            }
            corners.add(new double[] {xNow, y(now.targetKcal())});
        }
        return corners;
    }

    /** Dove scrivere «obiettivo 2600»: sopra l'ultimo tratto della linea. */
    public double targetLabelY() {
        return points.isEmpty() ? TOP : y(points.get(points.size() - 1).targetKcal()) - 4;
    }

    public int lastTargetKcal() {
        return points.isEmpty() ? 0 : points.get(points.size() - 1).targetKcal();
    }

    /** Le etichette sotto il grafico: i sette giorni di S, le quattro settimane di M, al più sei di Tutto. */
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
        return slots.stream().map(day -> new Tick(x(day), day, unit == Unit.DAY && day.equals(today))).toList();
    }

    /** Come si scrive un'etichetta dell'asse: il giorno della settimana, il giorno del mese, il mese. */
    public String tickPattern() {
        return range == Range.WEEK ? "EEE" : unit == Unit.MONTH ? "MMM" : "d MMM";
    }

    /** Come si scrive il giorno o il periodo nel fumetto del dito. */
    public String pointPattern() {
        return unit == Unit.DAY ? "EEE dd/MM" : unit == Unit.MONTH ? "MMM yyyy" : "d MMM";
    }

    /** Se un punto è una media: in M e Tutto sì, e il fumetto lo dice. */
    public boolean pointsAreAverages() {
        return unit != Unit.DAY;
    }

    private static String fmt(double value) {
        return String.format(java.util.Locale.ROOT, "%.1f", value);
    }
}
