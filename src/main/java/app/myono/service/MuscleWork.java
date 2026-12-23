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
import app.myono.model.SportType;
import app.myono.model.UserAccount;
import app.myono.model.WorkoutBlockLog;
import app.myono.model.WorkoutBlockRep;
import app.myono.model.WorkoutExerciseLog;
import app.myono.model.WorkoutSetLog;
import app.myono.repository.ActivitySourceRepository;
import app.myono.repository.UserAccountRepository;
import app.myono.repository.WorkoutSessionRepository;

/**
 * «Muscoli al lavoro» of a gym workout (10/12, Davide: «una silhouette umana [...] con evidenziati i gruppi muscolari che hanno
 * lavorato»).
 *
 * <p>The share and the colour of a group are its reps over the workout's reps (16/12, Luca: «il colore delle zone muscolari più
 * o meno lavorate in base al numero di serie e ripetizioni totali non sul peso»: with heavy presses and light BFR work the chest
 * was red and the rest looked idle). Until 16/12 they were its share of the tonnage. Every ticked set counts its reps, twice
 * with «Gamba singola» or «Braccio singolo»; the reps go to the exercise's muscles in the catalogue, the main ones full and the
 * helping ones half, so the shares add up to the whole; red is the group with most reps. The kg of each group and the tonnage
 * stay beside it: reps × kg, the body weight without a load. An hand-written exercise works the group the athlete chose for it
 * from the list of the card, full; without a choice on the exercise of the catalogue its name is
 * ({@link ExerciseCatalog#recognised}); with neither it works nothing. Java only, no model. One counted in seconds or metres
 * (a plank, a sled) is left out.
 *
 * <p>A CrossFit workout (13/12, Luca: «muscoli anche su CrossFit») works by its blocks that name an exercise of the catalogue:
 * every ticked set of the block counts its planned reps (and reps × kg for the tonnage), once per round of an AMRAP. A block
 * without reps (a run, a row for time) works nothing, like a plank.
 *
 * <p>No call to the model and one read of the workout, with the athlete inside the query.
 */
@Service
public class MuscleWork {

    private static final Map<CatalogExercise.Muscle, Double> RUN = Map.of(CatalogExercise.Muscle.CALVES, .35,
            CatalogExercise.Muscle.QUADRICEPS, .25, CatalogExercise.Muscle.HAMSTRINGS, .2, CatalogExercise.Muscle.GLUTES, .2);
    private static final Map<CatalogExercise.Muscle, Double> HILLS = Map.of(CatalogExercise.Muscle.QUADRICEPS, .5,
            CatalogExercise.Muscle.CALVES, .2, CatalogExercise.Muscle.HAMSTRINGS, .15, CatalogExercise.Muscle.GLUTES, .15);
    private static final Map<CatalogExercise.Muscle, Double> SWIM = Map.of(CatalogExercise.Muscle.LATS, .35,
            CatalogExercise.Muscle.SHOULDERS, .3, CatalogExercise.Muscle.TRICEPS, .2, CatalogExercise.Muscle.CHEST, .15);
    private static final Map<CatalogExercise.Muscle, Double> CORE = Map.of(CatalogExercise.Muscle.ABDOMINALS, .6,
            CatalogExercise.Muscle.LOWER_BACK, .4);
    private static final Map<CatalogExercise.Muscle, Double> WHOLE = Map.of(CatalogExercise.Muscle.QUADRICEPS, .25,
            CatalogExercise.Muscle.GLUTES, .2, CatalogExercise.Muscle.HAMSTRINGS, .15, CatalogExercise.Muscle.SHOULDERS, .15,
            CatalogExercise.Muscle.LATS, .15, CatalogExercise.Muscle.ABDOMINALS, .1);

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
        return sessions.findByIdAndUserId(sessionId, userId).flatMap(session -> of(session.getExercises(), this::exerciseOf,
                MuscleWork::chosen, session.getBlocks(), this::blockExercise, body, female));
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
            of(session.getExercises(), this::exerciseOf, MuscleWork::chosen, session.getBlocks(), this::blockExercise, bodyKg,
                    female).ifPresent(map -> maps.put(session.getId(), map));
        }
        return maps;
    }

    /**
     * How many sets each group did in a workout (22/12, the recovery figure of {@link MuscleRecovery}): every ticked set counts
     * one on the main muscles and half on the helping ones, once for a set done one side at a time, and once per round of an
     * AMRAP. The same exercises as the map: one counted in seconds or metres, or that nothing places, is left out.
     */
    Map<CatalogExercise.Muscle, Double> sets(app.myono.model.WorkoutSession session) {
        Map<CatalogExercise.Muscle, Double> sets = new EnumMap<>(CatalogExercise.Muscle.class);
        for (WorkoutBlockLog block : session.getBlocks()) {
            blockExercise(block).filter(found -> found.dose() == CatalogExercise.Dose.REPS).ifPresent(found -> {
                double done = block.getReps().stream().filter(rep -> rep.isCompleted() && reps(rep) > 0)
                        .mapToDouble(rep -> rep.getRounds() == null || rep.getRounds() <= 0 ? 1 : rep.getRounds()).sum();
                weights(found).forEach((muscle, weight) -> sets.merge(muscle, weight * done, Double::sum));
            });
        }
        for (WorkoutExerciseLog exercise : session.getExercises()) {
            Optional<CatalogExercise> found = exerciseOf(exercise);
            if (found.isPresent() && found.get().dose() != CatalogExercise.Dose.REPS) {
                continue;
            }
            long done = exercise.getSets().stream().filter(set -> set.isCompleted() && reps(set) > 0).count();
            (found.isPresent() ? weights(found.get()) : chosen(exercise))
                    .forEach((muscle, weight) -> sets.merge(muscle, weight * done, Double::sum));
        }
        sets.values().removeIf(count -> count <= 0);
        return sets;
    }

    /**
     * The groups a sport works, as parts of one, for a workout without exercises: what {@link MuscleRecovery} counts and what a row
     * of «Attività recenti» draws. Empty for a gym workout or a class from a watch, whose record does not say. An unknown sport
     * works like a run, as everywhere (09/11), and a Hyrox, an obstacle race or a CrossFit class the whole body.
     */
    static Map<CatalogExercise.Muscle, Double> worked(SportType sport) {
        return switch (sport) {
            case RUNNING, CYCLING, WALKING, OTHER -> RUN;
            case TRAIL, HIKING -> HILLS;
            case SWIMMING -> SWIM;
            case HYROX, OCR, CROSSFIT -> WHOLE;
            case STRENGTH, TRAINING -> Map.of();
        };
    }

    /** The same for a sport the athlete wrote, from the three regions its name was read to load. */
    static Map<CatalogExercise.Muscle, Double> worked(SportLoad read) {
        Map<CatalogExercise.Muscle, Double> parts = new EnumMap<>(CatalogExercise.Muscle.class);
        if (read.lower() != null) {
            RUN.forEach((muscle, part) -> parts.merge(muscle, part, Double::sum));
        }
        if (read.upper() != null) {
            SWIM.forEach((muscle, part) -> parts.merge(muscle, part, Double::sum));
        }
        if (read.core() != null) {
            CORE.forEach((muscle, part) -> parts.merge(muscle, part, Double::sum));
        }
        return parts;
    }

    /** The silhouette of a workout without exercises, from the groups its sport works; no group in colour when it does not say. */
    static MuscleMap ofSport(Map<CatalogExercise.Muscle, Double> worked, boolean female) {
        return mapOf(Map.of(), worked, female).orElseGet(() -> new MuscleMap(female, 0, List.of()));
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

    /** The exercise of the catalogue a block names, or the one its title is; empty for a station or a free block. */
    private Optional<CatalogExercise> blockExercise(WorkoutBlockLog block) {
        if (block.getStation() != null) {
            return Optional.empty();
        }
        return catalog.find(block.getCatalogId()).or(() -> catalog.recognised(block.getTitle()));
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
        return of(exercises, lookup, unknown, List.of(), block -> Optional.empty(), bodyKg, female);
    }

    /**
     * The same, with the blocks of a CrossFit workout.
     *
     * @param blockLookup the exercise of the catalogue a block names; empty leaves the block out
     */
    static Optional<MuscleMap> of(List<WorkoutExerciseLog> exercises,
            Function<WorkoutExerciseLog, Optional<CatalogExercise>> lookup,
            Function<WorkoutExerciseLog, Map<CatalogExercise.Muscle, Double>> unknown, List<WorkoutBlockLog> blocks,
            Function<WorkoutBlockLog, Optional<CatalogExercise>> blockLookup, BigDecimal bodyKg, boolean female) {
        Map<CatalogExercise.Muscle, Double> kg = new EnumMap<>(CatalogExercise.Muscle.class);
        Map<CatalogExercise.Muscle, Double> reps = new EnumMap<>(CatalogExercise.Muscle.class);
        double whole = 0;
        for (WorkoutBlockLog block : blocks) {
            Optional<CatalogExercise> found = blockLookup.apply(block);
            if (found.isEmpty() || found.get().dose() != CatalogExercise.Dose.REPS) {
                continue;
            }
            double lifted = 0;
            double done = 0;
            for (WorkoutBlockRep rep : block.getReps()) {
                if (rep.isCompleted()) {
                    lifted += lifted(rep, bodyKg);
                    done += reps(rep);
                }
            }
            place(kg, weights(found.get()), lifted);
            place(reps, weights(found.get()), done);
            whole += lifted;
        }
        for (WorkoutExerciseLog exercise : exercises) {
            Optional<CatalogExercise> found = lookup.apply(exercise);
            boolean timed = found.isPresent() && found.get().dose() != CatalogExercise.Dose.REPS;
            Map<CatalogExercise.Muscle, Double> weights = timed ? Map.<CatalogExercise.Muscle, Double>of()
                    : found.isPresent() ? weights(found.get()) : unknown.apply(exercise);
            boolean placed = weights.values().stream().mapToDouble(Double::doubleValue).sum() > 0;
            double lifted = 0;
            double done = 0;
            int sides = exercise.isSingleLimb() ? 2 : 1;
            for (WorkoutSetLog set : exercise.getSets()) {
                if (set.isCompleted()) {
                    // An exercise no muscle takes (timed, or unknown to the catalogue) counts its written loads only.
                    lifted += lifted(set, placed ? bodyKg : null) * sides;
                    done += reps(set) * sides;
                }
            }
            if (placed) {
                place(kg, weights, lifted);
                place(reps, weights, done);
            }
            whole += lifted;
        }
        return mapOf(kg, reps, whole, female);
    }

    /**
     * The map of a saved gym card done whole (21/12, Luca: «Ogni scheda memorizzata deve mostrare silouette dei muscoli
     * allenati facendola tutta»): every set counts its planned reps, twice for one side at a time, by the same rule as a
     * workout. A hand-written exercise works the group chosen for it; one counted in seconds or metres works nothing.
     */
    public Optional<MuscleMap> ofPlan(app.myono.dto.TrainingPlanView plan, boolean female) {
        if (plan == null || plan.exercises() == null) {
            return Optional.empty();
        }
        return ofPlan(plan.exercises(), exercise -> exercise.catalogId() == null && groupNamed(exercise.muscle()).isPresent()
                ? Optional.empty()
                : catalog.find(exercise.catalogId()).or(() -> catalog.recognised(exercise.name())), female);
    }

    /** The maps of these cards of the athlete, by card id, on the figure of their sex; a card that draws nothing is not there. */
    @Transactional(readOnly = true)
    public Map<UUID, MuscleMap> ofPlans(UUID userId, List<app.myono.dto.TrainingPlanView> cards) {
        boolean female = users.findById(userId).map(UserAccount::getSex).orElse(null) == Sex.FEMALE;
        Map<UUID, MuscleMap> maps = new java.util.HashMap<>();
        cards.forEach(card -> ofPlan(card, female).ifPresent(map -> maps.put(card.id(), map)));
        return maps;
    }

    /** The same from a card's exercises, with the exercise of the catalogue each one is. */
    static Optional<MuscleMap> ofPlan(List<app.myono.dto.PlanExerciseView> exercises,
            Function<app.myono.dto.PlanExerciseView, Optional<CatalogExercise>> lookup, boolean female) {
        Map<CatalogExercise.Muscle, Double> kg = new EnumMap<>(CatalogExercise.Muscle.class);
        Map<CatalogExercise.Muscle, Double> reps = new EnumMap<>(CatalogExercise.Muscle.class);
        for (app.myono.dto.PlanExerciseView exercise : exercises) {
            Optional<CatalogExercise> found = lookup.apply(exercise);
            if (found.isPresent() && found.get().dose() != CatalogExercise.Dose.REPS) {
                continue;
            }
            Map<CatalogExercise.Muscle, Double> weights = found.isPresent() ? weights(found.get())
                    : groupNamed(exercise.muscle()).map(muscle -> Map.of(muscle, 1.0)).orElse(Map.of());
            int sides = exercise.singleLimb() ? 2 : 1;
            double lifted = 0;
            double done = 0;
            for (app.myono.dto.PlanSetView set : exercise.sets() == null ? List.<app.myono.dto.PlanSetView>of() : exercise.sets()) {
                int count = leadingReps(set.reps());
                done += count * sides;
                lifted += set.weightKg() == null ? 0 : set.weightKg().doubleValue() * count * sides;
            }
            place(kg, weights, lifted);
            place(reps, weights, done);
        }
        return mapOf(kg, reps, female);
    }

    /** The groups by reps, red for the one with most, beside their kg; empty when no rep is placed. */
    private static Optional<MuscleMap> mapOf(Map<CatalogExercise.Muscle, Double> kg, Map<CatalogExercise.Muscle, Double> reps,
            boolean female) {
        return mapOf(kg, reps, kg.values().stream().mapToDouble(Double::doubleValue).sum(), female);
    }

    /**
     * The same with the workout's whole volume as its total (23/12, Luca: «Conta il volume più alto sempre»): what the muscles
     * took, plus the written loads of the exercises no muscle takes. The card, the page and the story read this one number.
     */
    private static Optional<MuscleMap> mapOf(Map<CatalogExercise.Muscle, Double> kg, Map<CatalogExercise.Muscle, Double> reps,
            double sum, boolean female) {
        double allReps = reps.values().stream().mapToDouble(Double::doubleValue).sum();
        if (allReps <= 0) {
            return Optional.empty();
        }
        double most = reps.values().stream().mapToDouble(Double::doubleValue).max().orElse(0);
        List<MuscleMap.Group> groups = new ArrayList<>();
        reps.entrySet().stream()
                .sorted(Map.Entry.<CatalogExercise.Muscle, Double>comparingByValue().reversed())
                .forEach(entry -> groups.add(new MuscleMap.Group(entry.getKey(), Math.round(kg.getOrDefault(entry.getKey(), 0.0)),
                        (int) Math.round(entry.getValue() * 100 / allReps), MuscleMap.colour(entry.getValue(), most))));
        return Optional.of(new MuscleMap(female, Math.round(sum), groups));
    }

    /** Shares what was lifted among the muscles by their weights, so the shares add up to the whole. */
    private static void place(Map<CatalogExercise.Muscle, Double> kg, Map<CatalogExercise.Muscle, Double> weights,
            double lifted) {
        double total = weights.values().stream().mapToDouble(Double::doubleValue).sum();
        if (total == 0 || lifted <= 0) {
            return;
        }
        double share = lifted / total;
        weights.forEach((muscle, weight) -> kg.merge(muscle, weight * share, Double::sum));
    }

    /** Main muscles 1, helping ones ½ (Davide, 10/12: «ok»). A muscle listed in both counts once, as main. */
    private static Map<CatalogExercise.Muscle, Double> weights(CatalogExercise exercise) {
        Map<CatalogExercise.Muscle, Double> weights = new EnumMap<>(CatalogExercise.Muscle.class);
        exercise.secondaryMuscles().forEach(muscle -> weights.put(muscle, 0.5));
        exercise.primaryMuscles().forEach(muscle -> weights.put(muscle, 1.0));
        return weights;
    }

    /** The reps of a set; written as a range they count the first («8-10»). */
    private static int reps(WorkoutSetLog set) {
        if (set.getReps() == null) {
            return 0;
        }
        Matcher reps = LEADING_REPS.matcher(set.getReps());
        return reps.find() ? Integer.parseInt(reps.group(1)) : 0;
    }

    /** The leading number of a written count of reps («8-10» counts 8); zero without one. */
    private static int leadingReps(String written) {
        if (written == null) {
            return 0;
        }
        Matcher reps = LEADING_REPS.matcher(written);
        return reps.find() ? Integer.parseInt(reps.group(1)) : 0;
    }

    /** The planned reps of a ticked set of a block, times the rounds of an AMRAP. */
    private static int reps(WorkoutBlockRep rep) {
        app.myono.model.TrainingPlanBlock.SetPlan plan = rep.getPlan();
        if (plan == null || plan.reps() == null || plan.reps() <= 0) {
            return 0;
        }
        return plan.reps() * (rep.getRounds() == null || rep.getRounds() <= 0 ? 1 : rep.getRounds());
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

    /**
     * The planned reps × kg of a ticked set of a block, the body weight without a load, times the rounds of an AMRAP; zero for
     * a set without reps.
     */
    private static double lifted(WorkoutBlockRep rep, BigDecimal bodyKg) {
        app.myono.model.TrainingPlanBlock.SetPlan plan = rep.getPlan();
        if (plan == null || plan.reps() == null || plan.reps() <= 0) {
            return 0;
        }
        BigDecimal kg = plan.weightKg() != null && plan.weightKg().signum() > 0 ? plan.weightKg() : bodyKg;
        int rounds = rep.getRounds() == null || rep.getRounds() <= 0 ? 1 : rep.getRounds();
        return kg == null ? 0 : kg.doubleValue() * plan.reps() * rounds;
    }

    private static final Pattern LEADING_REPS = Pattern.compile("^\\s*(\\d{1,4})");
}
