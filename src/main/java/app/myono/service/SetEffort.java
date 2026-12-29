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
    /** How much a record must be beaten by to be worth a bonus (29/12, Davide), and the most the bonus can be. */
    static final double RECORD_STEP = 0.10;
    static final double MOST_BONUS = 0.30;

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
        return strength <= 0 ? 0 : FLOOR + (1 - FLOOR) * closeness(strength, best);
    }

    /** How close a set of this strength came to the best, from zero to one. */
    private static double closeness(double strength, double best) {
        return best <= strength ? 1 : strength / best;
    }

    /**
     * What the ticked sets of an exercise, or of a block, count for.
     *
     * @param sets       the sets, each worth what it is against the best
     * @param loadedSets the part of them done with a written load
     * @param loadedKg   the kg of that part, twice one side at a time, each set's by how close it came to the best (29/12)
     */
    record Done(double sets, double loadedSets, double loadedKg) {

        static final Done NOTHING = new Done(0, 0, 0);
    }

    /**
     * What an exercise counts for: every ticked set with reps, each worth what it is against the best of its slot in
     * {@code against} and in the exercise itself, all raised by the bonus of a beaten record.
     */
    static Done done(WorkoutExerciseLog exercise, SetBests.Measure against,
            java.util.function.ToIntFunction<WorkoutSetLog> reps) {
        Map<String, Double> bests = against.best();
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
        double loadedSets = 0;
        double loadedKg = 0;
        for (WorkoutSetLog set : exercise.getSets()) {
            int count = reps.applyAsInt(set);
            double strength = strength(set.getWeightKg(), count);
            if (set.isCompleted() && strength > 0) {
                double top = best.get(ExerciseKey.slot(key, exercise.isSingleLimb(), loaded(set.getWeightKg())));
                sets += worth(strength, top);
                if (loaded(set.getWeightKg())) {
                    loadedSets += worth(strength, top);
                    loadedKg += set.getWeightKg().doubleValue() * count * (exercise.isSingleLimb() ? 2 : 1)
                            * closeness(strength, top);
                }
            }
        }
        double raise = 1 + bonus(exercise, against.records(), reps);
        return new Done(sets * raise, loadedSets * raise, loadedKg * raise);
    }

    /**
     * The bonus of an exercise that beat its record (29/12, Davide: «un bonus di % su un gruppo muscolare quando si supera il
     * massimo a storico di almeno il 10%, sotto il 10% niente bonus»): as much as the record was beaten by, up to
     * {@link #MOST_BONUS}. The record is the heaviest kg, or the most reps without a load; a new exercise has none to beat.
     */
    private static double bonus(WorkoutExerciseLog exercise, Map<String, Double> records,
            java.util.function.ToIntFunction<WorkoutSetLog> reps) {
        double bonus = 0;
        for (WorkoutSetLog set : exercise.getSets()) {
            boolean loaded = loaded(set.getWeightKg());
            Double record = records.get(ExerciseKey.slot(exercise.key().value(), exercise.isSingleLimb(), loaded));
            int count = reps.applyAsInt(set);
            if (set.isCompleted() && count > 0 && record != null) {
                double beaten = (loaded ? set.getWeightKg().doubleValue() : count) / record - 1;
                // 33 kg on 30 is a tenth, but not in binary.
                if (beaten > RECORD_STEP - 1e-9) {
                    bonus = Math.max(bonus, Math.min(beaten, MOST_BONUS));
                }
            }
        }
        return bonus;
    }
}
