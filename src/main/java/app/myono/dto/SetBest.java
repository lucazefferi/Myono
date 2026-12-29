package app.myono.dto;

import java.time.Instant;

/**
 * The strongest ticked set of one way of doing an exercise in one workout: what a later workout is measured against in
 * «Cosa hai allenato».
 *
 * @param slot     the exercise and the way it was done ({@link ExerciseKey#slot})
 * @param at       when that workout started
 * @param strength the kg raised by the reps, or the reps alone without a load
 * @param top      the heaviest kg of a set, or the most reps without a load: what a record is (29/12)
 */
public record SetBest(String slot, Instant at, double strength, double top) {
}
