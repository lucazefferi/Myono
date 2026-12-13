package app.myono.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.CatalogExercise;
import app.myono.dto.MuscleMap;
import app.myono.model.Sex;
import app.myono.model.UserAccount;
import app.myono.model.WorkoutExerciseLog;
import app.myono.model.WorkoutSetLog;
import app.myono.repository.ActivitySourceRepository;
import app.myono.repository.UserAccountRepository;
import app.myono.repository.WorkoutSessionRepository;

/**
 * «Muscoli al lavoro» of a gym workout (10/12, Davide: «una silhouette umana, maschio o femmina in base a sesso del
 * profilo, con evidenziati i gruppi muscolari che hanno lavorato e un colore dal rosso al blu in base alla % del
 * tonnellaggio totale che ha sollevato quel gruppo muscolare»).
 *
 * <p>The rules, his: every ticked set lifts reps × kg, twice with «Gamba singola» or «Braccio singolo»; an exercise without
 * a load lifts the athlete's body weight; the tonnage goes to the exercise's muscles in the catalogue, the main ones full
 * and the helping ones half, so the shares add up to the whole; red is the group that worked most in that workout. An
 * hand-written exercise lifts on the group the athlete chose for it from the list of the card, full; without a choice on
 * the exercise of the catalogue its name is ({@link ExerciseCatalog#recognised}); with neither it lifts nothing. Java only,
 * no model (10/12, Luca: «una mappa con chiave valore, gruppo muscolare e numero [...] basta Java»). One counted in seconds or
 * metres (a plank, a sled) lifts nothing, where reps × kg means nothing.
 *
 * <p>No call to the model and one read of the workout, with the athlete inside the query.
 */
@Service
public class MuscleWork {

    private final WorkoutSessionRepository sessions;
    private final UserAccountRepository users;
    private final ActivitySourceRepository sources;
    private final ExerciseCatalog catalog;

    public MuscleWork(WorkoutSessionRepository sessions, UserAccountRepository users, ActivitySourceRepository sources,
            ExerciseCatalog catalog) {
        this.sessions = sessions;
        this.users = users;
        this.sources = sources;
        this.catalog = catalog;
    }

    /** The map of a gym workout of this athlete, or empty when nothing in it can be placed on a muscle. */
    @Transactional(readOnly = true)
    public Optional<MuscleMap> ofSession(UUID userId, UUID sessionId) {
        Optional<UserAccount> athlete = users.findById(userId);
        BigDecimal body = athlete.map(UserAccount::getWeightKg).orElse(null);
        boolean female = athlete.map(UserAccount::getSex).orElse(null) == Sex.FEMALE;
        return sessions.findByIdAndUserId(sessionId, userId)
                .flatMap(session -> of(session.getExercises(), this::exerciseOf, MuscleWork::chosen, body, female));
    }

    /**
     * The maps of several gym workouts of this athlete in one read (13/12, the home's previews), by workout id; a workout
     * with nothing placed on a muscle is not in the map.
     *
     * @param bodyKg the athlete's weight, for an exercise without a load; null leaves those out
     */
    @Transactional(readOnly = true)
    public Map<UUID, MuscleMap> ofSessions(UUID userId, java.util.Collection<UUID> sessionIds, BigDecimal bodyKg,
            boolean female) {
        if (sessionIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, MuscleMap> maps = new java.util.HashMap<>();
        for (app.myono.model.WorkoutSession session : sessions.findByUserIdAndIdIn(userId, sessionIds)) {
            of(session.getExercises(), this::exerciseOf, MuscleWork::chosen, bodyKg, female)
                    .ifPresent(map -> maps.put(session.getId(), map));
        }
        return maps;
    }

    /** The group the athlete chose for a hand-written exercise, full; empty when none. */
    private static Map<CatalogExercise.Muscle, Double> chosen(WorkoutExerciseLog exercise) {
        Map<CatalogExercise.Muscle, Double> weights = new EnumMap<>(CatalogExercise.Muscle.class);
        groupNamed(exercise.getMuscle()).ifPresent(muscle -> weights.put(muscle, 1.0));
        return weights;
    }

    /** One of the eighteen groups by its name, as the list of the card sends it; empty for anything else. */
    public static Optional<CatalogExercise.Muscle> groupNamed(String name) {
        if (name == null || name.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(CatalogExercise.Muscle.valueOf(name.strip()));
        } catch (IllegalArgumentException notAGroup) {
            return Optional.empty();
        }
    }

    /** The same for the page of an activity, through the gym workout behind it; empty for anything else. */
    @Transactional(readOnly = true)
    public Optional<MuscleMap> ofActivity(UUID userId, UUID activityId) {
        return sources.sessionBehind(userId, activityId).flatMap(session -> ofSession(userId, session));
    }

    private Optional<CatalogExercise> exerciseOf(WorkoutExerciseLog exercise) {
        if (exercise.getCatalogId() == null && groupNamed(exercise.getMuscle()).isPresent()) {
            return Optional.empty();
        }
        return catalog.find(exercise.getCatalogId()).or(() -> catalog.recognised(exercise.getExerciseName()));
    }

    /**
     * The map from the exercises of a workout.
     *
     * @param bodyKg the athlete's weight, for an exercise without a load; null leaves those out
     */
    static Optional<MuscleMap> of(List<WorkoutExerciseLog> exercises,
            Function<WorkoutExerciseLog, Optional<CatalogExercise>> lookup, BigDecimal bodyKg, boolean female) {
        return of(exercises, lookup, exercise -> Map.of(), bodyKg, female);
    }

    /**
     * The same, with the groups of an exercise the catalogue does not know.
     *
     * @param unknown the groups of an exercise the catalogue does not place, with their weight; empty leaves it out
     */
    static Optional<MuscleMap> of(List<WorkoutExerciseLog> exercises,
            Function<WorkoutExerciseLog, Optional<CatalogExercise>> lookup,
            Function<WorkoutExerciseLog, Map<CatalogExercise.Muscle, Double>> unknown, BigDecimal bodyKg, boolean female) {
        Map<CatalogExercise.Muscle, Double> kg = new EnumMap<>(CatalogExercise.Muscle.class);
        for (WorkoutExerciseLog exercise : exercises) {
            Optional<CatalogExercise> found = lookup.apply(exercise);
            if (found.isPresent() && found.get().dose() != CatalogExercise.Dose.REPS) {
                continue;
            }
            Map<CatalogExercise.Muscle, Double> weights = found.isPresent() ? weights(found.get()) : unknown.apply(exercise);
            double total = weights.values().stream().mapToDouble(Double::doubleValue).sum();
            if (total == 0) {
                continue;
            }
            double lifted = 0;
            for (WorkoutSetLog set : exercise.getSets()) {
                if (set.isCompleted()) {
                    lifted += lifted(set, bodyKg) * (exercise.isSingleLimb() ? 2 : 1);
                }
            }
            double share = lifted / total;
            if (share > 0) {
                weights.forEach((muscle, weight) -> kg.merge(muscle, weight * share, Double::sum));
            }
        }
        double sum = kg.values().stream().mapToDouble(Double::doubleValue).sum();
        if (sum <= 0) {
            return Optional.empty();
        }
        double most = kg.values().stream().mapToDouble(Double::doubleValue).max().orElse(0);
        List<MuscleMap.Group> groups = new ArrayList<>();
        kg.entrySet().stream()
                .sorted(Map.Entry.<CatalogExercise.Muscle, Double>comparingByValue().reversed())
                .forEach(entry -> groups.add(new MuscleMap.Group(entry.getKey(), Math.round(entry.getValue()),
                        (int) Math.round(entry.getValue() * 100 / sum), MuscleMap.colour(entry.getValue(), most))));
        return Optional.of(new MuscleMap(female, Math.round(sum), groups));
    }

    /** Main muscles 1, helping ones ½ (Davide, 10/12: «ok»). A muscle listed in both counts once, as main. */
    private static Map<CatalogExercise.Muscle, Double> weights(CatalogExercise exercise) {
        Map<CatalogExercise.Muscle, Double> weights = new EnumMap<>(CatalogExercise.Muscle.class);
        exercise.secondaryMuscles().forEach(muscle -> weights.put(muscle, 0.5));
        exercise.primaryMuscles().forEach(muscle -> weights.put(muscle, 1.0));
        return weights;
    }

    /** Reps × kg of a set; the body weight when the set has no load. Reps written as a range count the first («8-10»). */
    private static double lifted(WorkoutSetLog set, BigDecimal bodyKg) {
        if (set.getReps() == null) {
            return 0;
        }
        Matcher reps = LEADING_REPS.matcher(set.getReps());
        if (!reps.find()) {
            return 0;
        }
        BigDecimal kg = set.getWeightKg() != null && set.getWeightKg().signum() > 0 ? set.getWeightKg() : bodyKg;
        return kg == null ? 0 : kg.doubleValue() * Integer.parseInt(reps.group(1));
    }

    private static final Pattern LEADING_REPS = Pattern.compile("^\\s*(\\d{1,4})");
}
