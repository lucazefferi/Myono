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
 * The home's small lines (Bento, 15/12): the last seven days of calories, steps, sleep and HRV, one SVG path each, and
 * the latest HRV for its tile. A figure with fewer than two days has no line.
 *
 * @param paths the path of each figure, by its slug ({@code calorie}, {@code passi}, {@code sonno}, {@code hrv})
 * @param hrv   the latest HRV in milliseconds, or null
 */
public record HomeLines(Map<String, String> paths, Integer hrv) {

    /** The days a line covers, today included. */
    public static final int DAYS = 7;

    /** Copied: the record does not change with whoever passed the map. */
    public HomeLines {
        paths = paths == null ? null : Collections.unmodifiableMap(new HashMap<>(paths));
    }

    /** Nothing from the phone: no line and no HRV. */
    public static HomeLines none() {
        return new HomeLines(Map.of(), null);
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
        return new HomeLines(paths, hrv);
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
