package app.hybrx.dto;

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
 * @param overWeek    change since the latest reading seven to fourteen days ago; null when there is
 *                    none in that window, which is different from zero
 * @param overMonth   the same over a month, against a reading thirty to sixty days ago
 * @param overSixMonths the same over six months, against a reading 180 to 360 days ago: the long
 *                    memory the coach reads as a summary (03/10)
 * @param targetKg    the goal from the profile, when one is set
 * @param readings    how many entries the trend was computed from, so a page can say "one reading" and
 *                    not draw a trend from it
 */
public record WeightTrend(LocalDate on, BigDecimal weightKg, BigDecimal overWeek,
        BigDecimal overMonth, BigDecimal overSixMonths, BigDecimal targetKg, int readings) {

    /** The shape before the six-month figure, which every page and test already builds. */
    public WeightTrend(LocalDate on, BigDecimal weightKg, BigDecimal overWeek, BigDecimal overMonth,
            BigDecimal targetKg, int readings) {
        this(on, weightKg, overWeek, overMonth, null, targetKg, readings);
    }

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM", Locale.ROOT);

    public static WeightTrend none() {
        return new WeightTrend(null, null, null, null, null, null, 0);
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

    /*
     * ---------- rimosso: il record Point ----------
     *
     * Portava il giorno, il peso e un'altezza in percentuale fra la lettura piu' leggera e la piu'
     * pesante della finestra. Il grafico adesso e' a punti uniti da una linea su un asse fisso 0-100
     * kg, quindi quella percentuale non e' piu' l'altezza di niente: la geometria la calcola
     * WeightChart, ed e' l'unico posto che la conosce.
     */
}
