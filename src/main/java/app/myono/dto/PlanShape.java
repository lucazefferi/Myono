package app.myono.dto;

import app.myono.model.GymPlace;
import app.myono.model.GymSplit;
import app.myono.model.SportType;
import java.io.Serializable;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * What the screens of «Nuovo piano» ask of the week (01/01): the main sport, how many sessions, and how the gym cards are.
 * Everything can be null or empty: then Myono chooses.
 *
 * @param main     «Qual è lo sport principale?»: with an odd number of sessions the one more is its own
 * @param sessions «Sedute a settimana»
 * @param muscles  «Tocca i gruppi muscolari su cui vuoi concentrarti»; empty for the whole body
 * @param minutes  how long a gym session is, or null
 * @param split    how the gym is divided, or null
 * @param km       the kilometres they run in a week now, or null
 * @param place    where this plan lifts, or null: where the profile says
 * @param before   the exercises of the cards just finished, which the new ones change; empty for any other plan
 */
public record PlanShape(SportType main, Integer sessions, List<CatalogExercise.Muscle> muscles, Integer minutes, GymSplit split,
        Integer km, GymPlace place, List<String> before)
        implements Serializable {

    private static final long serialVersionUID = 1L;

    public static final PlanShape NONE = new PlanShape(null, null, null, null, null, null, null, null);

    /** The sessions the page lets ask for: a day of rest always stays. */
    public static final int FEWEST = 2;
    public static final int MOST = 6;

    public PlanShape {
        muscles = muscles == null ? List.of() : List.copyOf(new LinkedHashSet<>(muscles));
        before = before == null ? List.of() : List.copyOf(before);
    }

    public PlanShape of(SportType sport, Integer times) {
        return new PlanShape(sport, times, muscles, minutes, split, km, place, before);
    }

    public PlanShape at(GymPlace where) {
        return new PlanShape(main, sessions, muscles, minutes, split, km, where, before);
    }

    public PlanShape running(Integer weeklyKm) {
        return new PlanShape(main, sessions, muscles, minutes, split, weeklyKm, place, before);
    }

    public PlanShape lifting(List<CatalogExercise.Muscle> groups, Integer howLong, GymSplit divided) {
        return new PlanShape(main, sessions, groups, howLong, divided, km, place, before);
    }
}
