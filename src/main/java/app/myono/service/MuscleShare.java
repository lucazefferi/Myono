package app.myono.service;

import java.util.EnumMap;
import java.util.Map;

import app.myono.dto.CatalogExercise.Muscle;
import app.myono.dto.MuscleMap;

/**
 * How the work of a workout, or of many, divides among the muscle groups: the shares and the colours of «Cosa hai allenato».
 *
 * <p>29/12, Davide, on a heavy row that gave the back less than three sets of crunches: «Il calcolo deve considerare numero di
 * serie, rep, volume, dimensione del muscolo». So half of a group's share is its sets, each worth what it is against the
 * athlete's best (its reps and its load, {@link SetEffort}) and more on a big muscle ({@link MuscleRecovery#size}); the other half
 * is its part of the kg lifted, each set's kg counted by how close it came to that best. Each half alone was wrong before: the kg
 * alone (until 16/12) left only the chest lit after a heavy bench, the sets alone the back at the bottom, and without the
 * closeness a light leg extension of many reps led a workout of arms (23/12).
 *
 * <p>A set without a written load has no kg to compare: it counts by its sets in both halves. With its body weight a crunch
 * would lift more than a row. The two rows of the back are one ({@link MuscleMap#listed}).
 */
final class MuscleShare {

    private final Map<Muscle, Double> sets = new EnumMap<>(Muscle.class);
    private final Map<Muscle, Double> unloaded = new EnumMap<>(Muscle.class);
    private final Map<Muscle, Double> kilos = new EnumMap<>(Muscle.class);

    /** Adds an exercise: its sets whole on every main muscle and half on the helping ones, its kg divided among them. */
    void add(Map<Muscle, Double> weights, SetEffort.Done done) {
        if (done.sets() <= 0) {
            return;
        }
        Map<Muscle, Double> listed = new EnumMap<>(Muscle.class);
        weights.forEach((muscle, weight) -> listed.merge(MuscleMap.listed(muscle), weight, Math::max));
        listed.forEach((muscle, weight) -> {
            double size = weight * MuscleRecovery.size(muscle);
            sets.merge(muscle, size * done.sets(), Double::sum);
            unloaded.merge(muscle, size * (done.sets() - done.loadedSets()), Double::sum);
        });
        double all = sum(weights);
        weights.forEach((muscle, weight) -> kilos.merge(MuscleMap.listed(muscle), weight / all * done.loadedKg(), Double::sum));
    }

    void add(MuscleShare other) {
        other.sets.forEach((muscle, more) -> sets.merge(muscle, more, Double::sum));
        other.unloaded.forEach((muscle, more) -> unloaded.merge(muscle, more, Double::sum));
        other.kilos.forEach((muscle, more) -> kilos.merge(muscle, more, Double::sum));
    }

    boolean isEmpty() {
        return sets.isEmpty();
    }

    /** What each group did, to be read against the others: the kg are brought to the measure of the sets that lifted them. */
    Map<Muscle, Double> scores() {
        double lifted = sum(kilos);
        double perKilo = lifted <= 0 ? 0 : (sum(sets) - sum(unloaded)) / lifted;
        Map<Muscle, Double> scores = new EnumMap<>(Muscle.class);
        sets.forEach((muscle, done) -> scores.put(muscle,
                done + unloaded.getOrDefault(muscle, 0.0) + perKilo * kilos.getOrDefault(muscle, 0.0)));
        return scores;
    }

    private static double sum(Map<Muscle, Double> parts) {
        return parts.values().stream().mapToDouble(Double::doubleValue).sum();
    }
}
