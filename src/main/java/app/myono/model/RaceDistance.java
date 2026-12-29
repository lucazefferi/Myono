package app.myono.model;

import java.math.BigDecimal;
import java.util.Locale;

/**
 * The distances of a running race that «Che gara è?» offers with one tap (28/12, and of its own since 29/12). Two have a block
 * of their own ({@link RaceGoal}); a 5 or a 10 km is a running plan that ends on the day; any other is its kilometres.
 */
public enum RaceDistance {

    KM5(null, new BigDecimal("5")),
    KM10(null, new BigDecimal("10")),
    HALF(RaceGoal.HALF_MARATHON, new BigDecimal("21.097")),
    MARATHON(RaceGoal.MARATHON, new BigDecimal("42.195")),
    OTHER(null, null);

    /** How far from its distance a written one can be, in kilometres: «21» and «21,1» are a half, «42,2» is a marathon. */
    private static final BigDecimal ABOUT = new BigDecimal("0.2");

    private final RaceGoal goal;
    private final BigDecimal km;

    RaceDistance(RaceGoal goal, BigDecimal km) {
        this.goal = goal;
        this.km = km;
    }

    /** The race the generator counts back from, or null. */
    public RaceGoal goal() {
        return goal;
    }

    /** Its kilometres; null for any other. */
    public BigDecimal km() {
        return km;
    }

    /** The end of the keys {@code plan.race.*}. */
    public String messageSuffix() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** One of the five, or null. */
    public static RaceDistance fromForm(String typed) {
        for (RaceDistance one : values()) {
            if (one.name().equals(typed)) {
                return one;
            }
        }
        return null;
    }

    /** The one these kilometres are, or {@link #OTHER}; null without any. */
    public static RaceDistance of(BigDecimal kilometres) {
        if (kilometres == null) {
            return null;
        }
        for (RaceDistance one : values()) {
            if (one.km != null && one.km.subtract(kilometres).abs().compareTo(ABOUT) <= 0) {
                return one;
            }
        }
        return OTHER;
    }
}
