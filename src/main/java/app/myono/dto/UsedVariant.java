package app.myono.dto;

import java.time.Instant;

/** A variant the athlete gave to an exercise, with the last workout that had it (23/12): a chip of «Imposta una variante». */
public record UsedVariant(String catalogId, String exerciseName, String variant, Instant last) {

    /** The exercise the variant is of, without the variant: what the chips of a card are found by. */
    public ExerciseKey exercise() {
        return ExerciseKey.ofLine(catalogId, exerciseName, null);
    }
}
