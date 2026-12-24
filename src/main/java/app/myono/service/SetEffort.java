package app.myono.service;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

import app.myono.dto.ExerciseKey;
import app.myono.model.WorkoutExerciseLog;
import app.myono.model.WorkoutSetLog;

/**
 * What a ticked set is worth in «Cosa hai allenato» and in the recovery figure (23/12, Luca: a leg extension with many reps at
 * a very low weight made the quadriceps the most worked group of a workout of arms): from half a set to a whole one, by how
 * close it came to the athlete's own best in that exercise. The strength of a set is its kg raised by its reps (Epley, reps
 * counted up to 30); without a load it is the reps. The best is the strongest set of the 180 days before the workout and of
 * the workout itself ({@link SetBests}), among sets done the same way ({@link ExerciseKey#slot}). The floor of a half is a
 * choice to confirm with Davide.
 */
final class SetEffort {

    static final double FLOOR = 0.5;
    static final int MOST_REPS = 30;
    static final Duration LOOK_BACK = Duration.ofDays(180);

    private SetEffort() {
    }

    /** The kg of a set raised by its reps, or the reps alone without a load; zero without reps. */
    static double strength(BigDecimal kg, int reps) {
        if (reps <= 0) {
            return 0;
        }
        return loaded(kg) ? kg.doubleValue() * (1 + Math.min(reps, MOST_REPS) / (double) MOST_REPS) : reps;
    }

    static boolean loaded(BigDecimal kg) {
        return kg != null && kg.signum() > 0;
    }

    /** What a set of this strength is worth against the best: a half at nothing, one at the best or over it. */
    static double worth(double strength, double best) {
        if (strength <= 0) {
            return 0;
        }
        return best <= strength ? 1 : FLOOR + (1 - FLOOR) * strength / best;
    }

    /**
     * The sets an exercise counts for: every ticked set with reps, each worth what it is against the best of its slot in
     * {@code bests} and in the exercise itself.
     */
    static double sets(WorkoutExerciseLog exercise, Map<String, Double> bests, java.util.function.ToIntFunction<WorkoutSetLog> reps) {
        Map<String, Double> best = new HashMap<>();
        String key = exercise.key().value();
        for (WorkoutSetLog set : exercise.getSets()) {
            if (set.isCompleted()) {
                String slot = ExerciseKey.slot(key, exercise.isSingleLimb(), loaded(set.getWeightKg()));
                best.merge(slot, Math.max(strength(set.getWeightKg(), reps.applyAsInt(set)), bests.getOrDefault(slot, 0.0)),
                        Math::max);
            }
        }
        double sets = 0;
        for (WorkoutSetLog set : exercise.getSets()) {
            if (set.isCompleted()) {
                String slot = ExerciseKey.slot(key, exercise.isSingleLimb(), loaded(set.getWeightKg()));
                sets += worth(strength(set.getWeightKg(), reps.applyAsInt(set)), best.get(slot));
            }
        }
        return sets;
    }
}
