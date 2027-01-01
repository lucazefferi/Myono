package app.myono.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.ToIntFunction;

import app.myono.model.SorenessArea;
import app.myono.util.SmoothPath;

/**
 * Read-only chart model for the athlete's recent subjective Check-ups.
 *
 * <p>Each metric remains a separate 1–5 series. Deliberately no aggregate score is calculated:
 * sleep and motivation improve as they rise, while fatigue, DOMS and stress become more adverse.
 *
 * <p><b>Dal 22/11 medie, fascia e il dito</b> (Davide: <i>«Troppi valori, diventa un grafico tutto a punte»</i>; la
 * regola dei grafici in {@code src/main/resources/CLAUDE.md}, DECISIONI 2026-11-22 (7)). I periodi restano 7, 30 e 90
 * giorni (<i>«check-up rimane con gli intervalli di ora»</i>):
 * <ul>
 *   <li><b>7 giorni</b>: un punto per check-up, e dal 01/01 dietro la fascia, larga quanto cambiano i giorni vicini;</li>
 *   <li><b>30 giorni</b>: la linea è la media dei 7 giorni fino a ogni check-up, la fascia «dove cadono di solito i voti»
 *       (la media più e meno lo scarto: con voti interi il più basso e il più alto vanno a gradini, provato sul mock), e i
 *       check-up come puntini dietro alla linea;</li>
 *   <li><b>90 giorni</b>: la media di ogni settimana, con la sua fascia.</li>
 * </ul>
 * <b>E la qualità del sonno porta il sonno rilevato</b> dall'orologio o da Salute, nel colore di dettaglio, quando nel
 * periodo ce n'è (Davide, 22/11): le ore su un asse suo, a destra, da 4 a 10, con le 7 ore all'altezza del 3, e le stesse
 * regole di medie e fascia.
 *
 * <p><b>And since 01/01 the tiredness carries Myono's estimate</b> ({@code FatigueEstimate}; Davide: <i>«voglio che la
 * stanchezza sia fatto con le due linee»</i>), in tenths on the same 1–5 axis as the votes.
 */
public record DailyCheckInTrendView(
        int days,
        LocalDate startDate,
        LocalDate endDate,
        LocalDate middleDate,
        List<Series> series) {

    private static final double LEFT = 20.0;
    private static final double RIGHT = 292.0;
    private static final double TOP = 14.0;
    private static final double BOTTOM = 86.0;
    /** Le ore rilevate sull'asse di destra: 4 ore in fondo, 10 in cima. */
    private static final int LOW_MINUTES = 240;
    private static final int HIGH_MINUTES = 600;
    /** I giorni della media della linea a 30 giorni. */
    public static final int MEAN_DAYS = 7;

    public DailyCheckInTrendView {
        if (days != 7 && days != 30 && days != 90) {
            throw new IllegalArgumentException("Check-up history range must be 7, 30 or 90 days");
        }
        series = List.copyOf(series);
    }

    /** Cosa vuol dire un punto: un check-up, la media dei 7 giorni, la settimana. */
    public enum Grain { DAY, MEAN7, WEEK }

    public static DailyCheckInTrendView of(int days, LocalDate endDate, List<DailyCheckInView> source) {
        return of(days, endDate, source, List.of());
    }

    /**
     * @param source i check-up dal giorno prima della prima media (sei giorni prima del periodo) alla fine
     * @param nights le notti rilevate, una per giorno, dello stesso intervallo; vuote senza orologio o Salute
     */
    public static DailyCheckInTrendView of(int days, LocalDate endDate, List<DailyCheckInView> source,
            List<HealthSleepView> nights) {
        return of(days, endDate, source, nights, Map.of());
    }

    /** @param tired Myono's estimate of the tiredness of each day, in tenths (24 is 2,4); empty when there is none */
    public static DailyCheckInTrendView of(int days, LocalDate endDate, List<DailyCheckInView> source,
            List<HealthSleepView> nights, Map<LocalDate, Integer> tired) {
        LocalDate startDate = endDate.minusDays(days - 1L);
        List<DailyCheckInView> rows = source == null ? List.of() : source.stream()
                .filter(row -> row != null && !row.day().isAfter(endDate)
                        && !row.day().isBefore(startDate.minusDays(MEAN_DAYS - 1L)))
                .sorted(Comparator.comparing(DailyCheckInView::day))
                .toList();
        Map<LocalDate, Integer> slept = new TreeMap<>();
        if (nights != null) {
            for (HealthSleepView night : nights) {
                // Una notte da zero minuti non è una notte dormita: il telefono la manda, e disegnata stava in fondo
                // all'asse, alle 4 ore, e abbassava la media (revisione del 22/11).
                if (night != null && night.minutes() > 0 && !night.date().isAfter(endDate)
                        && !night.date().isBefore(startDate.minusDays(MEAN_DAYS - 1L))) {
                    slept.put(night.date(), night.minutes());
                }
            }
        }
        Grain grain = days == 7 ? Grain.DAY : days == 30 ? Grain.MEAN7 : Grain.WEEK;
        Frame frame = new Frame(startDate, endDate, grain);

        List<Series> series = List.of(
                series(Metric.SLEEP, rows, frame, DailyCheckInView::sleepQuality, slept, HOURS),
                series(Metric.FATIGUE, rows, frame, DailyCheckInView::fatigueLevel, new TreeMap<>(tired), TENTHS),
                series(Metric.SORENESS, rows, frame, DailyCheckInView::sorenessLevel, Map.of(), HOURS),
                series(Metric.STRESS, rows, frame, DailyCheckInView::stressLevel, Map.of(), HOURS),
                series(Metric.MOTIVATION, rows, frame, DailyCheckInView::motivationLevel, Map.of(), HOURS));

        return new DailyCheckInTrendView(days, startDate, endDate, startDate.plusDays((days - 1L) / 2L), series);
    }

    public boolean hasData() {
        return !series.isEmpty() && series.get(0).latest() != null;
    }

    public Grain grain() {
        return days == 7 ? Grain.DAY : days == 30 ? Grain.MEAN7 : Grain.WEEK;
    }

    /** Il periodo disegnato e come si leggono i suoi punti. */
    private record Frame(LocalDate start, LocalDate end, Grain grain) {

        double x(LocalDate day) {
            long span = Math.max(1, ChronoUnit.DAYS.between(start, end));
            return LEFT + (RIGHT - LEFT) * ChronoUnit.DAYS.between(start, day) / (double) span;
        }

        boolean holds(LocalDate day) {
            return !day.isBefore(start) && !day.isAfter(end);
        }

        /** La settimana di un giorno: quella che finisce l'ultimo giorno del periodo, e le sette prima. */
        long week(LocalDate day) {
            return ChronoUnit.DAYS.between(day, end) / 7;
        }

        /**
         * Dove sta una settimana: a metà dei suoi sette giorni, per tutte e due le serie (revisione del 22/11: al giorno
         * medio dei valori, il voto e le ore della stessa settimana stavano su due x, e il pallino delle ore cadeva fuori
         * dalla sua curva).
         */
        LocalDate middleOf(long week) {
            return end.minusDays(7 * week + 3);
        }

        /** Come il fumetto dice una settimana: dal suo primo giorno, o dal primo del periodo se il periodo la taglia. */
        LocalDate firstOf(long week) {
            LocalDate first = end.minusDays(7 * week + 6);
            return first.isBefore(start) ? start : first;
        }
    }

    private static double voteY(double value) {
        return BOTTOM - ((value - 1) / 4.0) * (BOTTOM - TOP);
    }

    private static double minutesY(double minutes) {
        double share = (minutes - LOW_MINUTES) / (double) (HIGH_MINUTES - LOW_MINUTES);
        return BOTTOM - (BOTTOM - TOP) * Math.max(0, Math.min(1, share));
    }

    /** The axis of a second series: its bounds, and where a value stands in the drawing. */
    private record Scale(int low, int high, java.util.function.DoubleUnaryOperator y) {
    }

    private static final Scale HOURS = new Scale(LOW_MINUTES, HIGH_MINUTES, DailyCheckInTrendView::minutesY);
    private static final Scale TENTHS = new Scale(10, 50, tenths -> voteY(tenths / 10));

    /** Una serie disegnata: la linea, la fascia, i puntini, nelle coordinate del disegno. */
    public record Drawn(String line, String band, List<Dot> dots) {

        public Drawn {
            dots = List.copyOf(dots);
        }

        static Drawn none() {
            return new Drawn("", "", List.of());
        }
    }

    /** Un puntino, o il punto più recente acceso. */
    public record Dot(String cx, String cy) {}

    /** Una media per la linea: dove sta, il valore, la fascia, quanti valori e il più basso e il più alto. */
    private record Mean(LocalDate day, double mean, double low, double high, double spread, int count, int min, int max) {

        /**
         * The line on the day's own value, the band halfway between it and the days beside it, as wide as they differ (01/01):
         * around the value alone it copied the line, around the seven days it was flat. Never under half the usual spread, or
         * three equal days would pinch it to nothing.
         */
        Mean at(int value, Mean beside, double floor, double ceiling) {
            double middle = (value + beside.mean()) / 2;
            double half = Math.max(beside.spread(), spread / 2);
            return new Mean(day, value, Math.max(floor, middle - half), Math.min(ceiling, middle + half), half, count, min, max);
        }
    }

    /** Le medie di una serie secondo il periodo: un punto per valore, la media dei 7 giorni, la settimana. */
    private static List<Mean> means(Map<LocalDate, Integer> values, Frame frame, double floor, double ceiling) {
        List<Mean> means = new ArrayList<>();
        if (frame.grain() == Grain.WEEK) {
            Map<Long, List<Map.Entry<LocalDate, Integer>>> weeks = new LinkedHashMap<>();
            values.entrySet().stream().filter(e -> frame.holds(e.getKey()))
                    .forEach(e -> weeks.computeIfAbsent(frame.week(e.getKey()), k -> new ArrayList<>()).add(e));
            weeks.forEach((week, entries) -> means.add(
                    mean(frame.middleOf(week), entries.stream().map(Map.Entry::getValue).toList(), floor, ceiling)));
            return means;
        }
        for (Map.Entry<LocalDate, Integer> e : values.entrySet()) {
            if (!frame.holds(e.getKey())) {
                continue;
            }
            LocalDate first = e.getKey().minusDays(MEAN_DAYS - 1L);
            List<Integer> week = values.entrySet().stream()
                    .filter(o -> !o.getKey().isBefore(first) && !o.getKey().isAfter(e.getKey()))
                    .map(Map.Entry::getValue).toList();
            Mean usual = mean(e.getKey(), week, floor, ceiling);
            means.add(frame.grain() == Grain.DAY ? usual.at(e.getValue(), beside(values, e.getKey()), floor, ceiling) : usual);
        }
        return means;
    }

    /** The mean of a day, the one before and the one after, of those that have a value. */
    private static Mean beside(Map<LocalDate, Integer> values, LocalDate day) {
        List<Integer> days = java.util.stream.Stream.of(day.minusDays(1), day, day.plusDays(1)).map(values::get)
                .filter(java.util.Objects::nonNull).toList();
        return mean(day, days, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY);
    }

    private static Mean mean(LocalDate day, List<Integer> values, double floor, double ceiling) {
        double mean = values.stream().mapToInt(Integer::intValue).average().orElseThrow();
        double spread = Math.sqrt(values.stream().mapToDouble(v -> (v - mean) * (v - mean)).average().orElseThrow());
        int min = values.stream().mapToInt(Integer::intValue).min().orElseThrow();
        int max = values.stream().mapToInt(Integer::intValue).max().orElseThrow();
        return new Mean(day, mean, Math.max(floor, mean - spread), Math.min(ceiling, mean + spread), spread, values.size(),
                min, max);
    }

    private static Drawn draw(List<Mean> means, Map<LocalDate, Integer> values, Frame frame,
            java.util.function.DoubleUnaryOperator y) {
        if (means.isEmpty()) {
            return Drawn.none();
        }
        List<SmoothPath.Point> line = new ArrayList<>();
        List<SmoothPath.Point> upper = new ArrayList<>();
        List<SmoothPath.Point> lower = new ArrayList<>();
        for (Mean m : means) {
            double x = frame.x(m.day());
            line.add(new SmoothPath.Point(x, y.applyAsDouble(m.mean())));
            upper.add(new SmoothPath.Point(x, y.applyAsDouble(m.high())));
            lower.add(new SmoothPath.Point(x, y.applyAsDouble(m.low())));
        }
        // I puntini dei valori veri a 7 e 30 giorni («negli intervalli più piccoli lascerei i punti relativi ai rilievi»).
        List<Dot> dots = new ArrayList<>();
        if (frame.grain() != Grain.WEEK) {
            values.forEach((day, value) -> {
                if (frame.holds(day)) {
                    dots.add(new Dot(coordinate(frame.x(day)), coordinate(y.applyAsDouble(value))));
                }
            });
        }
        return new Drawn(SmoothPath.through(line), SmoothPath.band(upper, lower), dots);
    }

    private static Series series(Metric metric, List<DailyCheckInView> rows, Frame frame,
            ToIntFunction<DailyCheckInView> value, Map<LocalDate, Integer> slept, Scale scale) {
        Map<LocalDate, Integer> votes = new TreeMap<>();
        Map<LocalDate, Set<SorenessArea>> areas = new TreeMap<>();
        for (DailyCheckInView row : rows) {
            votes.put(row.day(), value.applyAsInt(row));
            areas.put(row.day(), row.sorenessAreas());
        }
        List<Mean> voteMeans = means(votes, frame, 1, 5);
        Drawn checkUps = draw(voteMeans, votes, frame, DailyCheckInTrendView::voteY);

        boolean withNights = slept.keySet().stream().anyMatch(frame::holds);
        List<Mean> nightMeans = withNights ? means(slept, frame, scale.low(), scale.high()) : List.of();
        Drawn detected = withNights ? draw(nightMeans, slept, frame, scale.y()) : null;

        // I punti del dito: un giorno (o una settimana) con il voto, le ore, o tutti e due.
        Map<LocalDate, Mean> voteAt = new TreeMap<>();
        voteMeans.forEach(m -> voteAt.put(m.day(), m));
        Map<LocalDate, Mean> nightAt = new TreeMap<>();
        nightMeans.forEach(m -> nightAt.put(m.day(), m));
        List<Point> points = new ArrayList<>();
        if (frame.grain() == Grain.WEEK) {
            Map<Long, Mean> votesByWeek = new TreeMap<>();
            voteMeans.forEach(m -> votesByWeek.put(frame.week(m.day()), m));
            Map<Long, Mean> nightsByWeek = new TreeMap<>();
            nightMeans.forEach(m -> nightsByWeek.put(frame.week(m.day()), m));
            java.util.SortedSet<Long> weeks = new java.util.TreeSet<>(Comparator.reverseOrder());
            weeks.addAll(votesByWeek.keySet());
            weeks.addAll(nightsByWeek.keySet());
            for (long week : weeks) {
                Mean vote = votesByWeek.get(week);
                Mean night = nightsByWeek.get(week);
                points.add(new Point(coordinate(frame.x(frame.middleOf(week))),
                        vote == null ? null : coordinate(voteY(vote.mean())),
                        night == null ? null : coordinate(scale.y().applyAsDouble(night.mean())), frame.firstOf(week), null,
                        vote == null ? null : oneDecimal(vote.mean()), vote == null ? null : vote.min(),
                        vote == null ? null : vote.max(), night == null ? null : (int) Math.round(night.mean()), null,
                        Set.of()));
            }
        } else {
            java.util.SortedSet<LocalDate> days = new java.util.TreeSet<>();
            votes.keySet().stream().filter(frame::holds).forEach(days::add);
            slept.keySet().stream().filter(frame::holds).forEach(days::add);
            for (LocalDate day : days) {
                Integer vote = votes.get(day);
                Integer minutes = slept.get(day);
                Mean voteMean = voteAt.get(day);
                Mean nightMean = nightAt.get(day);
                points.add(new Point(coordinate(frame.x(day)), vote == null ? null : coordinate(voteY(vote)),
                        minutes == null ? null : coordinate(scale.y().applyAsDouble(minutes)), day, vote,
                        frame.grain() == Grain.MEAN7 && voteMean != null ? oneDecimal(voteMean.mean()) : null, null, null,
                        minutes, frame.grain() == Grain.MEAN7 && nightMean != null ? (int) Math.round(nightMean.mean()) : null,
                        areas.getOrDefault(day, Set.of())));
            }
        }

        // L'ultimo check-up del periodo, l'ultima notte, e le medie del periodo per la riga in alto.
        Map.Entry<LocalDate, Integer> lastVote = votes.entrySet().stream().filter(e -> frame.holds(e.getKey()))
                .reduce((a, b) -> b).orElse(null);
        Latest latest = lastVote == null ? null
                : new Latest(lastVote.getKey(), lastVote.getValue(), areas.getOrDefault(lastVote.getKey(), Set.of()));
        BigDecimal periodMean = votes.entrySet().stream().filter(e -> frame.holds(e.getKey()))
                .mapToInt(Map.Entry::getValue).average().stream().mapToObj(DailyCheckInTrendView::oneDecimal)
                .findFirst().orElse(null);
        Integer lastNight = slept.entrySet().stream().filter(e -> frame.holds(e.getKey())).map(Map.Entry::getValue)
                .reduce((a, b) -> b).orElse(null);
        Integer periodNights = withNights ? (int) Math.round(slept.entrySet().stream().filter(e -> frame.holds(e.getKey()))
                .mapToInt(Map.Entry::getValue).average().orElseThrow()) : null;
        Dot lastDot = voteMeans.isEmpty() ? null : new Dot(coordinate(frame.x(voteMeans.get(voteMeans.size() - 1).day())),
                coordinate(voteY(voteMeans.get(voteMeans.size() - 1).mean())));
        Dot lastNightDot = nightMeans.isEmpty() ? null : new Dot(
                coordinate(frame.x(nightMeans.get(nightMeans.size() - 1).day())),
                coordinate(scale.y().applyAsDouble(nightMeans.get(nightMeans.size() - 1).mean())));
        return new Series(metric, checkUps, detected, points, latest, periodMean, lastNight, periodNights, lastDot,
                lastNightDot);
    }

    public enum Metric {
        SLEEP("sleep", "checkin.metric.sleep", true),
        FATIGUE("fatigue", "checkin.metric.fatigue", false),
        SORENESS("soreness", "checkin.metric.soreness.short", false),
        STRESS("stress", "checkin.metric.stress", false),
        MOTIVATION("motivation", "checkin.metric.motivation", true);

        private final String cssName;
        private final String messageKey;
        private final boolean positive;

        Metric(String cssName, String messageKey, boolean positive) {
            this.cssName = cssName;
            this.messageKey = messageKey;
            this.positive = positive;
        }

        public String cssName() {
            return cssName;
        }

        public String messageKey() {
            return messageKey;
        }

        public boolean positive() {
            return positive;
        }
    }

    /**
     * Una voce del check-up.
     *
     * @param checkUps     i voti: la linea, la fascia, i puntini
     * @param detected     il sonno rilevato o la stanchezza stimata, o null: solo per quelle due voci, e solo se nel periodo c'è un valore
     * @param points       i punti del dito
     * @param latest       l'ultimo check-up del periodo, o null
     * @param mean         la media dei voti del periodo, una cifra decimale
     * @param lastNight    l'ultimo valore di quella serie nel periodo, in minuti o in decimi, o null
     * @param meanNight    la sua media, o null
     */
    public record Series(Metric metric, Drawn checkUps, Drawn detected, List<Point> points, Latest latest,
            BigDecimal mean, Integer lastNight, Integer meanNight, Dot last, Dot lastDetected) {

        public Series {
            points = List.copyOf(points);
        }

        public boolean hasDetected() {
            return detected != null;
        }

        /** Whether the second series is Myono's estimate, in tenths of a vote, and not the hours slept. */
        public boolean estimated() {
            return detected != null && metric == Metric.FATIGUE;
        }

        public String lastNightLabel() {
            return lastNight == null ? null : HealthSleepView.asHoursAndMinutes(lastNight);
        }

        public String meanNightLabel() {
            return meanNight == null ? null : HealthSleepView.asHoursAndMinutes(meanNight);
        }
    }

    /** L'ultimo check-up del periodo: il giorno, il voto, e le zone dell'indolenzimento. */
    public record Latest(LocalDate day, int value, Set<SorenessArea> sorenessAreas) {

        public Latest {
            sorenessAreas = sorenessAreas == null ? Set.of() : Set.copyOf(sorenessAreas);
        }
    }

    /**
     * Un punto del dito.
     *
     * @param y         il voto nel disegno, o null in un giorno senza check-up
     * @param y2        le ore nel disegno, o null in un giorno senza notte rilevata
     * @param day       il giorno; per una settimana il suo primo giorno, mentre il punto sta a metà della settimana
     * @param value     il voto di quel giorno (null per una settimana)
     * @param mean      la media: dei 7 giorni a 30 giorni, della settimana a 90; null a 7 giorni
     * @param low       il voto più basso della settimana, a 90 giorni
     * @param high      il più alto
     * @param minutes   le ore dormite di quel giorno, o la media della settimana; per la stanchezza la stima, in decimi
     * @param meanMinutes la media dei 7 giorni delle ore, a 30 giorni
     */
    public record Point(String x, String y, String y2, LocalDate day, Integer value, BigDecimal mean, Integer low,
            Integer high, Integer minutes, Integer meanMinutes, Set<SorenessArea> sorenessAreas) {

        public Point {
            sorenessAreas = sorenessAreas == null ? Set.of() : Set.copyOf(sorenessAreas);
        }

        public boolean hasSorenessAreas() {
            return !sorenessAreas.isEmpty();
        }

        public String minutesLabel() {
            return minutes == null ? null : HealthSleepView.asHoursAndMinutes(minutes);
        }

        public String meanMinutesLabel() {
            return meanMinutes == null ? null : HealthSleepView.asHoursAndMinutes(meanMinutes);
        }
    }

    private static BigDecimal oneDecimal(double value) {
        return BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP);
    }

    private static String coordinate(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }
}
