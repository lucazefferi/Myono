package app.myono.model;

import java.util.Locale;

/**
 * The races «Quale gara?» offers with one tap (28/12). Three have a block of their own ({@link RaceGoal}); a 5 or a 10 km is a
 * running plan that ends on the day; any other race has the name the athlete writes.
 */
public enum PlanRace {

    KM5(null, "5 km"),
    KM10(null, "10 km"),
    HALF(RaceGoal.HALF_MARATHON, null),
    MARATHON(RaceGoal.MARATHON, null),
    HYROX(RaceGoal.HYROX, null),
    OTHER(null, null);

    private final RaceGoal goal;
    private final String distance;

    PlanRace(RaceGoal goal, String distance) {
        this.goal = goal;
        this.distance = distance;
    }

    /** The race the generator counts back from, or null. */
    public RaceGoal goal() {
        return goal;
    }

    /** The name of a race that is its distance, the same in every language, or null. */
    public String distance() {
        return distance;
    }

    /** The end of the keys {@code plan.race.*}. */
    public String messageSuffix() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** One of the six, or null. */
    public static PlanRace fromForm(String typed) {
        for (PlanRace one : values()) {
            if (one.name().equals(typed)) {
                return one;
            }
        }
        return null;
    }
}
