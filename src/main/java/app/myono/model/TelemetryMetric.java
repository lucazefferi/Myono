package app.myono.model;

import java.util.Locale;
import java.util.Optional;

/**
 * The telemetry columns a chart may request.
 *
 * <p>An enum rather than a list of strings, because the column name ends up inside the SQL text —
 * a column cannot be a bind parameter — and accepting arbitrary input there would be a SQL
 * injection hole. With an enum the unsafe case cannot be expressed: a request either resolves to
 * one of these constants or is rejected before any query is built.
 *
 * @see #fromCode(String)
 */
public enum TelemetryMetric {

    HEART_RATE("hr", "bpm"),
    PACE("pace_s_km", "s/km"),
    SPEED("speed_m_s", "m/s"),
    POWER("power_w", "W"),
    /**
     * As the device stored it: per leg for anything on foot. The chart receives it as the sport
     * reads it - steps a minute for a run, and the unit with it ({@code Cadence}).
     */
    CADENCE("cadence", "rpm"),
    ALTITUDE("altitude_m", "m"),
    DISTANCE("distance_m", "m"),
    /** The running dynamics (V163, 14/10): how far the body rises and falls each step. */
    VERTICAL_OSCILLATION("vertical_oscillation_mm", "mm"),
    /** The oscillation over the step length. */
    VERTICAL_RATIO("vertical_ratio", "%"),
    /** How long the foot stays on the ground each step. */
    GROUND_CONTACT("ground_contact_ms", "ms"),
    /**
     * The slope, in percent (13/12): not a column but worked out from the height and the distance
     * ({@code Grade}), for a phone workout as for a {@code .FIT}.
     */
    GRADE("grade_pct", "%");

    private final String column;
    private final String unit;

    TelemetryMetric(String column, String unit) {
        this.column = column;
        this.unit = unit;
    }

    /** True for a series computed from others, which no query reads as a column. */
    public boolean derived() {
        return this == GRADE;
    }

    /** The database column, safe to place in SQL because it can only come from this enum. */
    public String column() {
        return column;
    }

    /** Display unit, sent alongside the values so the browser never has to guess. */
    public String unit() {
        return unit;
    }

    /**
     * Resolves the name used in URLs and JSON.
     *
     * @param code a metric code such as {@code hr}
     * @return the metric, or empty when the code is not one we serve
     */
    public static Optional<TelemetryMetric> fromCode(String code) {
        if (code == null) {
            return Optional.empty();
        }
        String normalized = code.trim().toLowerCase(Locale.ROOT);
        for (TelemetryMetric metric : values()) {
            if (metric.column.equals(normalized)) {
                return Optional.of(metric);
            }
        }
        return Optional.empty();
    }
}
