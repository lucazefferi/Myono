package app.myono.dto;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import app.myono.dto.PhoneHistoryView.Range;
import app.myono.dto.PhoneHistoryView.Unit;
import app.myono.util.SmoothPath;

/**
 * Il grafico «Deficit e surplus» dello storico dell'alimentazione (Luca, 01/12). <b>Dal 01/01 a barre</b> (Davide, dal mock
 * approvato): la riga in mezzo è quello che quel giorno si poteva mangiare, e ogni barra dice quanto si è andati sopra o sotto.
 * Prima era la curva delle mangiate contro una linea a gradini, e la differenza andava letta fra due linee.
 *
 * <p>Quello che si poteva mangiare è l'obiettivo, più le attive oltre il movimento che contiene già ({@link CalorieBalance}, dal
 * 30/12); obiettivo e attive sono tenuti da V271 a partire dal 01/12. <b>Conta solo un giorno con dei pasti e con un
 * obiettivo</b>: un giorno senza pasti non è un deficit, è un giorno non registrato. <b>Oggi si vede ma non conta</b> (01/01):
 * è in corso, e a mezzogiorno entrava nella media come un deficit di mille calorie.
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

    private static final double LEFT = 30;
    private static final double RIGHT = 290;
    /** La riga di quello che si poteva mangiare, e l'aria fra lei e la prima tacca. */
    private static final double ZERO = 76;
    private static final double AIR = 4;
    /** Una tacca con il suo vuoto, quant'è alta, e quante ne ha la barra più lunga. */
    private static final double PITCH = 6;
    private static final double TICK = 3.4;
    private static final int MOST_BARS = 9;
    private static final double WIDEST = 26;
    /** Con più barre di così i numeri si toccano: restano sotto il dito. */
    private static final int MOST_LABELS = 7;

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

    /** Un'etichetta sotto il grafico. */
    public record Tick(double x, LocalDate from, boolean today) {
    }

    /**
     * Una barra a tacche, dalla riga verso l'alto (surplus) o verso il basso.
     *
     * @param end    dove finisce, per il dito
     * @param labelY dove si scrive {@code label}, o null senza numero
     */
    public record Bar(double x, double width, double start, double end, Double labelY, String label, boolean surplus,
            boolean today, String lights) {
    }

    public static CalorieBalanceTrend empty(Range range, LocalDate today) {
        return new CalorieBalanceTrend(range, Unit.DAY, today.minusDays(6), today, today, List.of());
    }

    public boolean hasData() {
        return !points.isEmpty();
    }

    // ---------- le due caselle ----------

    /** I punti che contano: tutti, meno oggi. */
    private List<Point> closed() {
        return points.stream().filter(p -> !isToday(p)).toList();
    }

    /** Se c'è almeno un giorno finito: il primo giorno c'è solo oggi, e una media non c'è ancora. */
    public boolean hasClosedDays() {
        return countedDays() > 0;
    }

    /** Le mangiate al giorno, in media sui giorni contati. */
    public int averageEaten() {
        return average(closed().stream().mapToLong(p -> (long) p.eatenKcal() * p.days()).sum());
    }

    /** Quelle che si potevano mangiare, in media sugli stessi giorni. */
    public int averageTarget() {
        return average(closed().stream().mapToLong(p -> (long) p.targetKcal() * p.days()).sum());
    }

    /** Lo strumento della media: le mangiate su quelle che si potevano mangiare. */
    public NutritionDay.Bar averageBar() {
        return NutritionDay.Bar.of(averageEaten(), averageTarget());
    }

    /** Lo strumento dei giorni in deficit, sui giorni contati. */
    public NutritionDay.Bar deficitBar() {
        return NutritionDay.Bar.of(deficitDays(), countedDays());
    }

    private int average(long sum) {
        int days = countedDays();
        return days == 0 ? 0 : (int) Math.round(sum / (double) days);
    }

    /** Quanto sopra o sotto l'obiettivo, in media al giorno sui giorni contati: negativo è un deficit. */
    public int averageGap() {
        return average(closed().stream().mapToLong(p -> (long) p.gapKcal() * p.days()).sum());
    }

    /** {@link #averageGap()} senza il segno, per la casella. */
    public int averageGapKcal() {
        return Math.abs(averageGap());
    }

    public boolean averageIsSurplus() {
        return averageGap() > 0;
    }

    public int countedDays() {
        return closed().stream().mapToInt(Point::days).sum();
    }

    public int deficitDays() {
        return closed().stream().mapToInt(Point::deficitDays).sum();
    }

    public int surplusDays() {
        return countedDays() - deficitDays();
    }

    // ---------- il disegno ----------

    private double x(LocalDate day) {
        long span = ChronoUnit.DAYS.between(slotFrom, slotTo);
        return span <= 0 ? (LEFT + RIGHT) / 2 : LEFT + (RIGHT - LEFT) * ChronoUnit.DAYS.between(slotFrom, day) / (double) span;
    }

    private boolean isToday(Point point) {
        return unit == Unit.DAY && point.from().equals(today);
    }

    /** Una barra per punto, nello stesso ordine: la più lunga ha {@value #MOST_BARS} tacche, le altre in proporzione. */
    public List<Bar> bars() {
        int most = Math.max(1, closed().stream().mapToInt(p -> Math.abs(p.gapKcal())).max().orElse(1));
        double width = Math.min(WIDEST, (RIGHT - LEFT) / Math.max(1, slots() - 1) * .6);
        return points.stream().map(p -> {
            double x = x(p.from());
            String lights = "lights-" + Math.max(0, Math.min(20, Math.round((x - LEFT) / (RIGHT - LEFT) * 20))) * 5;
            if (isToday(p)) {
                return new Bar(x, width, ZERO, ZERO, null, "", p.surplus(), true, lights);
            }
            double length = Math.max(1, Math.round(Math.abs(p.gapKcal()) * MOST_BARS / (double) most)) * PITCH - (PITCH - TICK);
            int up = p.surplus() ? -1 : 1;
            double end = ZERO + up * (AIR + length);
            return new Bar(x, width, ZERO + up * AIR, end,
                    points.size() > MOST_LABELS ? null : end + (p.surplus() ? -4 : 12),
                    p.gapKcal() == 0 ? "0" : (p.surplus() ? "+" : "−") + Math.abs(p.gapKcal()), p.surplus(), false, lights);
        }).toList();
    }

    /** Quanti posti ha l'asse: i giorni, le settimane o i mesi, anche quelli senza niente. */
    private long slots() {
        ChronoUnit step = unit == Unit.DAY ? ChronoUnit.DAYS : unit == Unit.WEEK ? ChronoUnit.WEEKS : ChronoUnit.MONTHS;
        return step.between(slotFrom, slotTo) + 1;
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
}
