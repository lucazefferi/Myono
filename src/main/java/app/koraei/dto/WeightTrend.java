package app.koraei.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * What the scales have been saying.
 *
 * <p>One reading is a number the athlete already knows and half of them argue with — 400 g up after a
 * salty dinner is not a gain. What this carries instead is the reading <em>and</em> its direction over
 * a week and over a month, which is the only form in which a weight is worth showing.
 *
 * @param on          the day of the latest reading; null when nobody has ever weighed in
 * @param weightKg    that reading
 * @param overWeek    change since the last reading a week or more ago; null when there is none to
 *                    compare with, which is different from zero
 * @param overMonth   the same over a month
 * @param targetKg    the goal from the profile, when one is set
 * @param readings    how many entries the trend was computed from, so a page can say "one reading" and
 *                    not draw a trend from it
 */
public record WeightTrend(LocalDate on, BigDecimal weightKg, BigDecimal overWeek,
        BigDecimal overMonth, BigDecimal targetKg, int readings) {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM", Locale.ROOT);

    public static WeightTrend none() {
        return new WeightTrend(null, null, null, null, null, 0);
    }

    public boolean exists() {
        return weightKg != null;
    }

    /** Whether there is enough history for a direction to mean anything. */
    public boolean hasTrend() {
        return overWeek != null || overMonth != null;
    }

    public String dayLabel() {
        return on == null ? "" : DAY.format(on);
    }

    public boolean hasTarget() {
        return targetKg != null;
    }

    /** How far the target still is, always as a positive distance — the direction is obvious. */
    public BigDecimal toTarget() {
        return hasTarget() && exists() ? weightKg.subtract(targetKg).abs() : null;
    }

    /**
     * The message-key suffix for a change: up, down or steady.
     *
     * <p>Under 100 g over a week is the scales, not the athlete, and calling it a loss would teach
     * them to read noise as progress. It is the same threshold in both directions.
     */
    public static String directionOf(BigDecimal change) {
        if (change == null) {
            return "unknown";
        }
        BigDecimal rounded = change.setScale(1, RoundingMode.HALF_UP);
        if (rounded.abs().compareTo(new BigDecimal("0.1")) <= 0) {
            return "steady";
        }
        return rounded.signum() > 0 ? "up" : "down";
    }

    /** The size of a change without its sign: the direction is a word, not a minus. */
    public static BigDecimal sizeOf(BigDecimal change) {
        return change == null ? null : change.abs().setScale(1, RoundingMode.HALF_UP);
    }

    /**
     * One weigh-in on the chart.
     *
     * @param heightPercent where this reading sits between the lightest and the heaviest in the
     *                      window — see WeightLogService for why it is not a share of an axis from zero
     */
    public record Point(LocalDate day, BigDecimal weightKg, double heightPercent) {

        public String dayLabel() {
            return DAY.format(day);
        }

        /** The stylesheet's height classes, in fives, like every other chart here. */
        public String heightClass() {
            int clamped = (int) Math.max(0, Math.min(100, Math.round(heightPercent)));
            return "line-" + Math.round(clamped / 5.0) * 5;
        }
    }
}
