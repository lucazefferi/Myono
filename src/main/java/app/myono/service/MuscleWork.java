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
import app.myono.model.BodyArea;
import app.myono.model.Sex;
import app.myono.model.TrainingPlanExercise;
import app.myono.model.UserAccount;
import app.myono.model.WorkoutExerciseLog;
import app.myono.model.WorkoutSetLog;
import app.myono.repository.ActivitySourceRepository;
import app.myono.repository.TrainingPlanRepository;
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
 * exercise the catalogue does not know, by its link or its name, lifts on the group the athlete chose for it from the list
 * of the card, or else on the groups the model read from its name (the zones of {@link ExerciseReader}), all full; with
 * neither it lifts nothing (10/12, Davide: «il modello deve capire quell'esercizio scritto a cosa, che muscoli allena»). One
 * counted in seconds or metres (a plank, a sled) lifts nothing, where reps × kg means nothing.
 *
 * <p>No call to the model and one read of the workout, with the athlete inside the query.
 */
@Service
public class MuscleWork {

    private final WorkoutSessionRepository sessions;
    private final UserAccountRepository users;
    private final ActivitySourceRepository sources;
    private final ExerciseCatalog catalog;
    private final TrainingPlanRepository plans;

    public MuscleWork(WorkoutSessionRepository sessions, UserAccountRepository users, ActivitySourceRepository sources,
            ExerciseCatalog catalog, TrainingPlanRepository plans) {
        this.sessions = sessions;
        this.users = users;
        this.sources = sources;
        this.catalog = catalog;
        this.plans = plans;
    }

    /** The map of a gym workout of this athlete, or empty when nothing in it can be placed on a muscle. */
    @Transactional(readOnly = true)
    public Optional<MuscleMap> ofSession(UUID userId, UUID sessionId) {
        Optional<UserAccount> athlete = users.findById(userId);
        BigDecimal body = athlete.map(UserAccount::getWeightKg).orElse(null);
        boolean female = athlete.map(UserAccount::getSex).orElse(null) == Sex.FEMALE;
        return sessions.findByIdAndUserId(sessionId, userId).flatMap(session -> {
            Map<UUID, TrainingPlanExercise> lines = new java.util.HashMap<>();
            if (session.getPlanId() != null) {
                plans.findByIdAndUserId(session.getPlanId(), userId)
                        .ifPresent(plan -> plan.getExercises().forEach(line -> lines.put(line.getId(), line)));
            }
            return of(session.getExercises(), this::exerciseOf, exercise -> chosenOrRead(exercise, lines), body, female);
        });
    }

    /** The group the athlete chose, or else the groups the model read from the name, all full; empty when neither. */
    private static Map<CatalogExercise.Muscle, Double> chosenOrRead(WorkoutExerciseLog exercise,
            Map<UUID, TrainingPlanExercise> lines) {
        Map<CatalogExercise.Muscle, Double> weights = new EnumMap<>(CatalogExercise.Muscle.class);
        Optional<CatalogExercise.Muscle> chosen = groupNamed(exercise.getMuscle());
        if (chosen.isPresent()) {
            weights.put(chosen.get(), 1.0);
            return weights;
        }
        TrainingPlanExercise line = exercise.getPlanExerciseId() == null ? null : lines.get(exercise.getPlanExerciseId());
        if (line != null) {
            line.getLoadedZones().ifPresent(zones -> zones.forEach(zone -> groupOf(zone)
                    .ifPresent(muscle -> weights.put(muscle, 1.0))));
        }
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

    /**
     * The muscle group of a zone the model read (04/11, {@link BodyArea}); empty for a joint (elbow, knee, hip, ankle), which
     * is strained rather than trained.
     */
    static Optional<CatalogExercise.Muscle> groupOf(BodyArea zone) {
        return Optional.ofNullable(switch (zone) {
            case NECK -> CatalogExercise.Muscle.NECK;
            case SHOULDER -> CatalogExercise.Muscle.SHOULDERS;
            case CHEST -> CatalogExercise.Muscle.CHEST;
            case UPPER_BACK -> CatalogExercise.Muscle.LATS;
            case LOWER_BACK -> CatalogExercise.Muscle.LOWER_BACK;
            case BICEPS -> CatalogExercise.Muscle.BICEPS;
            case TRICEPS -> CatalogExercise.Muscle.TRICEPS;
            case WRIST -> CatalogExercise.Muscle.FOREARMS;
            case CORE -> CatalogExercise.Muscle.ABDOMINALS;
            case GLUTES -> CatalogExercise.Muscle.GLUTES;
            case QUADS -> CatalogExercise.Muscle.QUADRICEPS;
            case HAMSTRINGS -> CatalogExercise.Muscle.HAMSTRINGS;
            case CALF -> CatalogExercise.Muscle.CALVES;
            default -> null;
        });
    }

    /** Big groups first: a bench press read as chest, shoulder and triceps starts the list on the chest. */
    private static final List<BodyArea> BIGGEST_FIRST = List.of(BodyArea.QUADS, BodyArea.GLUTES, BodyArea.HAMSTRINGS,
            BodyArea.CHEST, BodyArea.UPPER_BACK, BodyArea.SHOULDER, BodyArea.LOWER_BACK, BodyArea.BICEPS, BodyArea.TRICEPS,
            BodyArea.CALF, BodyArea.CORE, BodyArea.WRIST, BodyArea.NECK);

    /** The main group among the zones the model read, for the list of the card to start on. */
    public static Optional<CatalogExercise.Muscle> mainOf(java.util.Set<BodyArea> zones) {
        return BIGGEST_FIRST.stream().filter(zones::contains).map(MuscleWork::groupOf).flatMap(Optional::stream).findFirst();
    }

    /** The same for the page of an activity, through the gym workout behind it; empty for anything else. */
    @Transactional(readOnly = true)
    public Optional<MuscleMap> ofActivity(UUID userId, UUID activityId) {
        return sources.sessionBehind(userId, activityId).flatMap(session -> ofSession(userId, session));
    }

    private Optional<CatalogExercise> exerciseOf(WorkoutExerciseLog exercise) {
        return catalog.find(exercise.getCatalogId()).or(() -> catalog.named(exercise.getExerciseName()));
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
