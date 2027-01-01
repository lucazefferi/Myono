package app.myono.dto;

import app.myono.model.RaceDistance;
import app.myono.model.RaceGoal;
import app.myono.model.SportType;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * The race a new plan prepares, as its two screens ask it (29/12, Davide: «chiedermi espressamente che tipo di gara è, sport,
 * eventuale distanza, data, luogo, per il piano e per la card in app»). «Che gara è?» gives the first six, «Quando e dove?» the
 * others; for a race of the calendar the date is there already, and only the first screen is asked.
 *
 * @param sport     the sport of the race; {@link SportType#OTHER} with the name written in {@code sportName}
 * @param distance  the distance touched, for a race on the road
 * @param km        the kilometres written, where no distance of ours says them
 * @param climb     the metres uphill
 * @param details   what the athlete says of it in their words: the coach that reads the plan reads them, and the date keeps them
 * @param name      how they call it, or null
 * @param months    in how many months, when the day is not known
 * @param targetS   the time they want, in seconds, or null (01/01)
 */
public record RaceAnswer(SportType sport, String sportName, RaceDistance distance, BigDecimal km, Integer climb, String details,
        String name, String place, Integer months, LocalDate on, Integer targetS) implements Serializable {

    private static final long serialVersionUID = 1L;

    /** Nothing said. */
    public static final RaceAnswer NONE = new RaceAnswer(null, null, null, null, null, null, null, null, null, null, null);

    /** «Che gara è?»: another race has no time of the one before. */
    public RaceAnswer is(SportType which, String written, RaceDistance far, BigDecimal kilometres, Integer up, String words) {
        return new RaceAnswer(which, written, far, kilometres, up, words, name, place, months, on, null);
    }

    /** «Quando e dove?». */
    public RaceAnswer at(String called, String where, Integer inMonths, LocalDate day) {
        return new RaceAnswer(sport, sportName, distance, km, climb, details, called, where, day == null ? inMonths : null, day, targetS);
    }

    /** With the time they want, or none. */
    public RaceAnswer in(Integer seconds) {
        return new RaceAnswer(sport, sportName, distance, km, climb, details, name, place, months, on, seconds);
    }

    /** The kilometres of the race, touched or written; null when they are not said. */
    public BigDecimal kilometres() {
        return distance != null && distance.km() != null ? distance.km() : km;
    }

    public RaceCourse course() {
        return new RaceCourse(kilometres(), climb, place);
    }

    /** The race with a block of its own, or null. */
    public RaceGoal goal() {
        if (sport == SportType.HYROX) {
            return RaceGoal.HYROX;
        }
        RaceDistance ran = sport == SportType.RUNNING ? RaceDistance.of(kilometres()) : null;
        return ran == null ? null : ran.goal();
    }

    /** Whether «Che gara è?» has its answer: on the road the distance is the plan, and elsewhere it is said by who knows it. */
    public boolean knowsWhat() {
        return sport != null && (sport != SportType.OTHER || sportName != null && !sportName.isBlank())
                && (sport != SportType.RUNNING || kilometres() != null);
    }

    public boolean knowsWhen() {
        return months != null || on != null;
    }
}
