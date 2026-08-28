package app.koraei.dto;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;

import app.koraei.model.SorenessArea;

/**
 * Read-only chart model for the athlete's recent subjective Check-ups.
 *
 * <p>Each metric remains a separate 1–5 series. Deliberately no aggregate score is calculated:
 * sleep and motivation improve as they rise, while fatigue, DOMS and stress become more adverse.
 */
public record DailyCheckInTrendView(
        int days,
        LocalDate startDate,
        LocalDate endDate,
        LocalDate middleDate,
        List<Series> series) {

    private static final DateTimeFormatter SHORT_DATE =
            DateTimeFormatter.ofPattern("dd/MM", Locale.ROOT);
    private static final DateTimeFormatter FULL_DATE =
            DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.ROOT);

    private static final double LEFT = 20.0;
    private static final double RIGHT = 300.0;
    private static final double TOP = 14.0;
    private static final double BOTTOM = 86.0;

    public DailyCheckInTrendView {
        if (days != 7 && days != 30 && days != 90) {
            throw new IllegalArgumentException("Check-up history range must be 7, 30 or 90 days");
        }
        series = List.copyOf(series);
    }

    public static DailyCheckInTrendView of(
            int days,
            LocalDate endDate,
            List<DailyCheckInView> source) {
        LocalDate startDate = endDate.minusDays(days - 1L);
        List<DailyCheckInView> rows = source == null
                ? List.of()
                : source.stream()
                        .filter(row -> row != null
                                && !row.day().isBefore(startDate)
                                && !row.day().isAfter(endDate))
                        .sorted(Comparator.comparing(DailyCheckInView::day))
                        .toList();

        List<Series> series = List.of(
                series(Metric.SLEEP, rows, startDate, days, DailyCheckInView::sleepQuality),
                series(Metric.FATIGUE, rows, startDate, days, DailyCheckInView::fatigueLevel),
                series(Metric.SORENESS, rows, startDate, days, DailyCheckInView::sorenessLevel),
                series(Metric.STRESS, rows, startDate, days, DailyCheckInView::stressLevel),
                series(Metric.MOTIVATION, rows, startDate, days, DailyCheckInView::motivationLevel));

        return new DailyCheckInTrendView(
                days,
                startDate,
                endDate,
                startDate.plusDays((days - 1L) / 2L),
                series);
    }

    public String startLabel() {
        return SHORT_DATE.format(startDate);
    }

    public String middleLabel() {
        return SHORT_DATE.format(middleDate);
    }

    public String endLabel() {
        return SHORT_DATE.format(endDate);
    }

    public boolean hasData() {
        return !series.isEmpty() && !series.get(0).points().isEmpty();
    }

    private static Series series(
            Metric metric,
            List<DailyCheckInView> rows,
            LocalDate startDate,
            int days,
            ToIntFunction<DailyCheckInView> value) {
        List<Point> points = rows.stream()
                .map(row -> point(row, value.applyAsInt(row), startDate, days))
                .toList();
        String polyline = points.stream()
                .map(point -> String.format(
                        Locale.ROOT,
                        "%.2f,%.2f",
                        point.x(),
                        point.y()))
                .collect(Collectors.joining(" "));
        return new Series(metric, polyline, points);
    }

    private static Point point(
            DailyCheckInView row,
            int value,
            LocalDate startDate,
            int days) {
        long offset = ChronoUnit.DAYS.between(startDate, row.day());
        double x = LEFT + ((double) offset / (days - 1L)) * (RIGHT - LEFT);
        double y = BOTTOM - ((value - 1) / 4.0) * (BOTTOM - TOP);
        return new Point(
                row.day(),
                value,
                x,
                y,
                row.sorenessAreas(),
                row.feedback());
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

    public record Series(Metric metric, String polyline, List<Point> points) {

        public Series {
            points = List.copyOf(points);
        }

        public Point latest() {
            return points.isEmpty() ? null : points.get(points.size() - 1);
        }
    }

    public record Point(
            LocalDate day,
            int value,
            double x,
            double y,
            Set<SorenessArea> sorenessAreas,
            String feedback) {

        public Point {
            sorenessAreas = sorenessAreas == null ? Set.of() : Set.copyOf(sorenessAreas);
            feedback = feedback == null || feedback.isBlank() ? null : feedback.strip();
        }

        public String label() {
            return SHORT_DATE.format(day);
        }

        public String accessibleLabel() {
            return FULL_DATE.format(day);
        }

        public boolean hasSorenessAreas() {
            return !sorenessAreas.isEmpty();
        }
    }
}
