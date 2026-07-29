package app.koraei.model;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * How much the athlete moves in a week, as the multiplier on resting metabolism.
 *
 * <p>This replaces a single hardcoded 1.55 that was applied to everybody. The comment justifying that
 * constant said the formula's own error was larger than the gap between neighbouring factors, and for
 * one step that is true — but the distance from sedentary to six sessions a week is 1.2 to 1.725,
 * which on a 1700 kcal resting rate is nearly 900 kcal a day. That is not inside anybody's error bar.
 *
 * <p>The factors are the conventional Harris-Benedict activity levels, and the wording is the
 * question an athlete can answer about themselves: not "moderately active", which invites everybody
 * to pick the middle, but a count of sessions.
 */
public enum Lifestyle {

    /** Desk work, no training. */
    SEDENTARY("sedentary", 1.2),

    /** Moves daily, trains once or twice a week. */
    BALANCED("balanced", 1.375),

    /** Trains three to five times a week. */
    ACTIVE("active", 1.55),

    /** More than five sessions a week. */
    ATHLETE("athlete", 1.725);

    /** Used when the athlete has not answered yet: the middle of the range, as before. */
    public static final Lifestyle DEFAULT = ACTIVE;

    private final String id;
    private final double activityFactor;

    Lifestyle(String id, double activityFactor) {
        this.id = id;
        this.activityFactor = activityFactor;
    }

    public String id() {
        return id;
    }

    /** What resting metabolism is multiplied by to get the day's energy need. */
    public double activityFactor() {
        return activityFactor;
    }

    /** The message key suffix, derived rather than typed twice. */
    public String messageSuffix() {
        return id;
    }

    public static Optional<Lifestyle> fromId(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        String trimmed = id.trim().toLowerCase(Locale.ROOT);
        return Arrays.stream(values()).filter(level -> level.id.equals(trimmed)).findFirst();
    }

    public static Lifestyle fromIdOrDefault(String id) {
        return fromId(id).orElse(DEFAULT);
    }
}
