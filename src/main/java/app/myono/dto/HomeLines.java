package app.myono.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import app.myono.repository.PhoneHistoryRepository.FigureDay;
import app.myono.util.SmoothPath;

/**
 * The home's small lines (Bento, 15/12): the last seven days of calories, steps, sleep and HRV, one SVG path each, the
 * latest HRV, the calories of the closed days as a line with its dots, and the steps as seven columns. A figure with fewer
 * than two days has no line.
 *
 * @param paths the path of each figure, by its slug ({@code calorie}, {@code passi}, {@code sonno}, {@code hrv})
 * @param hrv   the latest HRV in milliseconds, or null
 * @param burn  the dots of «Bruciate oggi»: the six days before today that were read, oldest first, the last one lit; empty
 *              with fewer than two (20/12, Luca: «Escludi oggi, grafico solo fino a ultimo giorno confermato»)
 * @param burnPath the curve through {@link #burn}, or null without it
 * @param steps the steps of the seven days as columns, the same way (15/12 night, Luca: «Passi metterei colonne con ultimi 7
 *              giorni»)
 */
public record HomeLines(Map<String, String> paths, Integer hrv, List<Dot> burn, String burnPath, List<Column> steps) {

    /**
     * A dot of the «Bruciate oggi» line, on a 120 by 40 box.
     *
     * @param day  the closed day
     * @param x    its place
     * @param y    its height, the week's highest at the top
     * @param last true for the latest closed day, the lit dot
     */
    public record Dot(LocalDate day, double x, double y, boolean last) {
    }

    /**
     * A day's column of the steps.
     *
     * @param day    the day
     * @param height the height in percent of the week's highest day, 0 for a day the phone did not send
     * @param today  true for today, the lit column
     */
    public record Column(LocalDate day, int height, boolean today) {

        /** The height to the nearest ten, the class that draws it: the CSP lets no style be written. */
        public int step() {
            return Math.round(height / 10f) * 10;
        }
    }

    /** The days a line covers, today included. */
    public static final int DAYS = 7;

    /** Copied: the record does not change with whoever passed the map. */
    public HomeLines {
        paths = paths == null ? null : Collections.unmodifiableMap(new HashMap<>(paths));
        burn = burn == null ? List.of() : List.copyOf(burn);
        steps = steps == null ? List.of() : List.copyOf(steps);
    }

    /** Nothing from the phone: no line and no HRV. */
    public static HomeLines none() {
        return new HomeLines(Map.of(), null, List.of(), null, List.of());
    }

    /** The lines of the days read from {@code since}, one slot per day, newest on the right. */
    public static HomeLines of(List<FigureDay> days, LocalDate since) {
        Map<String, List<FigureDay>> byFigure = new HashMap<>();
        for (FigureDay day : days) {
            if (day.value() != null) {
                byFigure.computeIfAbsent(day.figure(), key -> new ArrayList<>()).add(day);
            }
        }
        Map<String, String> paths = new HashMap<>();
        byFigure.forEach((figure, read) -> {
            if (read.size() >= 2) {
                paths.put(figure, path(read, since));
            }
        });
        Integer hrv = byFigure.getOrDefault("hrv", List.of()).stream()
                .max(java.util.Comparator.comparing(FigureDay::day))
                .map(day -> day.value().setScale(0, RoundingMode.HALF_UP).intValueExact())
                .orElse(null);
        List<Dot> burn = burnDots(byFigure.getOrDefault("calorie", List.of()), since);
        String burnPath = burn.isEmpty() ? null
                : SmoothPath.through(burn.stream().map(dot -> new SmoothPath.Point(dot.x(), dot.y())).toList());
        return new HomeLines(paths, hrv, burn, burnPath, columns(byFigure.getOrDefault("passi", List.of()), since));
    }

    /** The dots of the closed days, today left out: today's calories are still growing. */
    private static List<Dot> burnDots(List<FigureDay> read, LocalDate since) {
        LocalDate today = since.plusDays(DAYS - 1);
        List<FigureDay> closed = new ArrayList<>(read.stream().filter(day -> day.day().isBefore(today)).toList());
        if (closed.size() < 2) {
            return List.of();
        }
        closed.sort(java.util.Comparator.comparing(FigureDay::day));
        BigDecimal low = closed.stream().map(FigureDay::value).min(BigDecimal::compareTo).orElseThrow();
        BigDecimal high = closed.stream().map(FigureDay::value).max(BigDecimal::compareTo).orElseThrow();
        double span = high.subtract(low).doubleValue();
        List<Dot> dots = new ArrayList<>();
        for (int i = 0; i < closed.size(); i++) {
            FigureDay day = closed.get(i);
            double x = 6 + ChronoUnit.DAYS.between(since, day.day()) * (108.0 / (DAYS - 2));
            double y = span == 0 ? 20 : 34 - (day.value().subtract(low).doubleValue() / span) * 28;
            dots.add(new Dot(day.day(), Math.round(x * 10) / 10.0, Math.round(y * 10) / 10.0, i == closed.size() - 1));
        }
        return dots;
    }

    /** One column per day from {@code since}, empty when no day was read. */
    private static List<Column> columns(List<FigureDay> read, LocalDate since) {
        if (read.isEmpty()) {
            return List.of();
        }
        BigDecimal high = read.stream().map(FigureDay::value).max(BigDecimal::compareTo).orElseThrow();
        Map<LocalDate, BigDecimal> byDay = new HashMap<>();
        read.forEach(day -> byDay.put(day.day(), day.value()));
        List<Column> columns = new ArrayList<>();
        for (int i = 0; i < DAYS; i++) {
            LocalDate day = since.plusDays(i);
            BigDecimal value = byDay.get(day);
            int height = value == null || high.signum() <= 0 ? 0
                    : value.multiply(BigDecimal.valueOf(100)).divide(high, 0, RoundingMode.HALF_UP).intValue();
            columns.add(new Column(day, height, i == DAYS - 1));
        }
        return columns;
    }

    /** The path of a figure, or null when it has no line. */
    public String path(String figure) {
        return paths.get(figure);
    }

    /** A curve on a 100 by 28 box, each day at its own place and the values on the height the week spans. */
    private static String path(List<FigureDay> read, LocalDate since) {
        List<FigureDay> sorted = new ArrayList<>(read);
        sorted.sort(java.util.Comparator.comparing(FigureDay::day));
        BigDecimal low = sorted.stream().map(FigureDay::value).min(BigDecimal::compareTo).orElseThrow();
        BigDecimal high = sorted.stream().map(FigureDay::value).max(BigDecimal::compareTo).orElseThrow();
        double span = high.subtract(low).doubleValue();
        List<SmoothPath.Point> points = new ArrayList<>();
        for (FigureDay day : sorted) {
            double x = 2 + ChronoUnit.DAYS.between(since, day.day()) * (96.0 / (DAYS - 1));
            double y = span == 0 ? 14 : 25 - (day.value().subtract(low).doubleValue() / span) * 22;
            points.add(new SmoothPath.Point(x, y));
        }
        return SmoothPath.through(points);
    }
}
