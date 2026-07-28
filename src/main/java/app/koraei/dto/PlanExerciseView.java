package app.koraei.dto;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** One exercise and its sets, in order. */
public record PlanExerciseView(UUID id, String name, String notes, List<PlanSetView> sets) {

    /**
     * The sets as a coach would write them: "4x8" when they are all the same, the count otherwise.
     *
     * <p>Most schedules repeat one prescription, and collapsing it is what makes a card scannable —
     * four rows saying "8" tell you less than one line saying "4x8". A pyramid does not collapse, so
     * it gets the count alone rather than a number that would be a lie about three of its four sets.
     *
     * @return null when there are no sets, so the caller can leave the line out entirely
     */
    public String describeSets() {
        if (sets.isEmpty()) {
            return null;
        }
        String first = sets.get(0).reps();
        boolean uniform = sets.stream().allMatch(set -> Objects.equals(set.reps(), first));
        return uniform && first != null ? sets.size() + "x" + first : String.valueOf(sets.size());
    }

    /**
     * The rest, when every set shares one — "90", for the card to render as "90s rest".
     *
     * <p>Same rule as {@link #describeSets()}: a single number is printed only when it is true of
     * every set. Mixed rests print nothing rather than the first one.
     */
    public Short uniformRestSeconds() {
        if (sets.isEmpty()) {
            return null;
        }
        Short first = sets.get(0).restSeconds();
        boolean uniform = sets.stream().allMatch(set -> Objects.equals(set.restSeconds(), first));
        return uniform ? first : null;
    }
}
