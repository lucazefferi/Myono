package app.myono.dto;

import app.myono.model.SportType;
import java.io.Serializable;

/**
 * What the athlete said of the race of a plan, beside its name and its day ({@link RaceAnswer}): for its date in the calendar and
 * for the coach that reads the plan.
 *
 * @param sportName the name of a sport the app does not have, or null
 * @param details   their words on it, or null
 * @param targetS   the time they want, in seconds, or null
 */
public record RaceBrief(SportType sport, String sportName, RaceCourse course, String details, Integer targetS) implements Serializable {

    private static final long serialVersionUID = 1L;

    /** Nothing said, or no race. */
    public static final RaceBrief NONE = new RaceBrief(null, null, RaceCourse.NONE, null, null);

    public RaceBrief {
        course = course == null ? RaceCourse.NONE : course;
        details = details == null || details.isBlank() ? null : details.strip();
    }

    /** Without a time to reach. */
    public RaceBrief(SportType sport, String sportName, RaceCourse course, String details) {
        this(sport, sportName, course, details, null);
    }

    public static RaceBrief of(RaceAnswer race) {
        return new RaceBrief(race.sport(), race.sport() == SportType.OTHER ? race.sportName() : null, race.course(), race.details(), race.targetS());
    }

    /** Whether there is something for the coach to weigh: how it climbs, or what they wrote. */
    public boolean saysMore() {
        return details != null || course.climb() != null;
    }
}
