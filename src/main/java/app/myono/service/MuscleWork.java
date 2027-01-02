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
import app.myono.dto.ExerciseKey;
import app.myono.dto.MuscleMap;
import app.myono.dto.YearRecap;
import app.myono.model.Sex;
import app.myono.model.SportType;
import app.myono.model.UserAccount;
import app.myono.model.WorkoutBlockLog;
import app.myono.model.WorkoutBlockRep;
import app.myono.model.WorkoutExerciseLog;
import app.myono.model.WorkoutSetLog;
import app.myono.repository.ActivitySourceRepository;
import app.myono.repository.GymRecordRepository;
import app.myono.repository.UserAccountRepository;
import app.myono.repository.WorkoutSessionRepository;

/**
 * «Muscoli al lavoro» of a gym workout (10/12, Davide: «una silhouette umana [...] con evidenziati i gruppi muscolari che hanno
 * lavorato»).
 *
 * <p>The share and the colour of a group come from its sets, its kg and its size ({@link MuscleShare}; 29/12, Davide). A set is
 * worth from a half to one by how close it came to the athlete's best in that exercise ({@link SetEffort}; 23/12, Luca: «trovare un modo algoritmico per mettere in
 * correlazione ripetizioni, serie e carico»). By reps alone (16/12) a leg extension with many reps at a very low weight made
 * the quadriceps 30% of a workout of arms; by tonnage (until 16/12) heavy presses made the chest red and the rest idle. A set
 * done one side at a time is one set. The sets go to the exercise's muscles in the catalogue, whole on every main one and half
 * on the helping ones, more when the exercise beat its record by a tenth; red is the group that worked most. The kg of each group and the volume stay
 * beside it: reps × kg, twice one side at a time, the body weight without a load. An hand-written exercise works the group the
 * athlete chose for it from the list of the card, full; without a choice on the exercise of the catalogue its name is
 * ({@link ExerciseCatalog#recognised}); with neither it works nothing. Java only, no model. One counted in seconds or metres
 * (a plank, a sled) is left out.
 *
 * <p>A CrossFit workout (13/12, Luca: «muscoli anche su CrossFit») works by its blocks that name an exercise of the catalogue:
 * every ticked set of the block counts one, once per round of an AMRAP (and its planned reps × kg for the volume). A block
 * without reps (a run, a row for time) works nothing, like a plank. A saved card counts every planned set as one.
 *
 * <p>No call to the model; one read of the workout and one of the athlete's bests, with the athlete inside the queries.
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
    private final GymRecordRepository records;

    public MuscleWork(WorkoutSessionRepository sessions, UserAccountRepository users, ActivitySourceRepository sources,
            ExerciseCatalog catalog, GymRecordRepository records) {
        this.sessions = sessions;
        this.users = users;
        this.sources = sources;
        this.catalog = catalog;
        this.records = records;
    }

    /**
     * The athlete's strongest sets these workouts are measured against, each against those before it ({@link SetBests}):
     * from the 180 days before the first of them up to the last, and the records of all the history. None without workouts.
     */
    @Transactional(readOnly = true)
    public SetBests bests(UUID userId, java.util.Collection<app.myono.model.WorkoutSession> workouts) {
        java.util.Optional<java.time.Instant> first = workouts.stream().map(app.myono.model.WorkoutSession::getStartedAt)
                .filter(java.util.Objects::nonNull).min(java.util.Comparator.naturalOrder());
        java.util.Optional<java.time.Instant> last = workouts.stream().map(app.myono.model.WorkoutSession::getStartedAt)
                .filter(java.util.Objects::nonNull).max(java.util.Comparator.naturalOrder());
        if (first.isEmpty() || last.isEmpty()) {
            return SetBests.none();
        }
        return new SetBests(records.bestSets(userId, first.get().minus(SetEffort.LOOK_BACK), last.get().plusSeconds(1)));
    }

    /** The map of a gym workout of this athlete, or empty when nothing in it can be placed on a muscle. */
    @Transactional(readOnly = true)
    public Optional<MuscleMap> ofSession(UUID userId, UUID sessionId) {
        Optional<UserAccount> athlete = users.findById(userId);
        BigDecimal body = athlete.map(UserAccount::getWeightKg).orElse(null);
        boolean female = athlete.map(UserAccount::getSex).orElse(null) == Sex.FEMALE;
        return sessions.findByIdAndUserId(sessionId, userId).flatMap(session -> of(session.getExercises(), this::exerciseOf,
                MuscleWork::chosen, session.getBlocks(), this::blockExercise, body, female,
                bests(userId, List.of(session)).of(session.getStartedAt())));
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
        List<app.myono.model.WorkoutSession> workouts = sessions.findByUserIdAndIdIn(userId, sessionIds);
        SetBests bests = bests(userId, workouts);
        for (app.myono.model.WorkoutSession session : workouts) {
            of(session.getExercises(), this::exerciseOf, MuscleWork::chosen, session.getBlocks(), this::blockExercise, bodyKg,
                    female, bests.of(session.getStartedAt())).ifPresent(map -> maps.put(session.getId(), map));
        }
        return maps;
    }

    /**
     * What the gym workouts of a year did together (27/12, «Il tuo 2026»).
     *
     * @param muscles the one map of all their sets, or null when no set can be placed on a muscle
     * @param kilos the sum of the volumes their pages show, each rounded as its page rounds it
     * @param favourite the exercise with most ticked sets, null without any
     * @param sessions the workouts with something ticked, which the other numbers come from
     */
    public record YearOfLifting(MuscleMap muscles, long kilos, YearRecap.Favourite favourite, int sessions) {
    }

    /**
     * Many gym workouts of this athlete as one, in one read (27/12): each weighed against the bests before its own day, as
     * its page does, and the shares taken from all the sets together, because the average of the workouts' shares would count
     * a short one as much as a long one. A workout the map cannot draw brings its written loads, the number its card shows.
     *
     * @param bodyKg the athlete's weight, for an exercise without a load; null leaves those out
     */
    @Transactional(readOnly = true)
    public YearOfLifting ofAll(UUID userId, java.util.Collection<UUID> sessionIds, BigDecimal bodyKg, boolean female) {
        if (sessionIds.isEmpty()) {
            return new YearOfLifting(null, 0, null, 0);
        }
        List<app.myono.model.WorkoutSession> workouts = sessions.findByUserIdAndIdIn(userId, sessionIds);
        SetBests bests = bests(userId, workouts);
        Map<String, Optional<CatalogExercise>> recognised = new java.util.HashMap<>();
        Function<WorkoutExerciseLog, Optional<CatalogExercise>> lookup = exercise -> exerciseOf(exercise,
                name -> recognised.computeIfAbsent(name, catalog::recognised));
        Tally year = new Tally();
        List<UUID> undrawn = new ArrayList<>();
        long kilos = 0;
        Map<YearRecap.Favourite, Integer> done = new java.util.HashMap<>();
        int withSets = 0;
        for (app.myono.model.WorkoutSession session : workouts) {
            Tally one = tally(session.getExercises(), lookup, MuscleWork::chosen, session.getBlocks(), this::blockExercise,
                    bodyKg, bests.of(session.getStartedAt()));
            if (countSets(session, lookup, done) || one.draws()) {
                withSets++;
            }
            if (one.draws()) {
                year.add(one);
                kilos += Math.round(one.lifted);
            } else {
                undrawn.add(session.getId());
            }
        }
        kilos += writtenLoads(userId, undrawn);
        return new YearOfLifting(mapOf(year.kg, year.share.scores(), kilos, female).orElse(null), kilos, favourite(done), withSets);
    }

    /**
     * Adds the ticked sets of a workout to the ones of each exercise; one the catalogue knows is one under all the names it
     * was written with. Whether anything was ticked.
     */
    private static boolean countSets(app.myono.model.WorkoutSession session,
            Function<WorkoutExerciseLog, Optional<CatalogExercise>> lookup, Map<YearRecap.Favourite, Integer> done) {
        boolean any = false;
        for (WorkoutExerciseLog exercise : session.getExercises()) {
            int ticked = (int) exercise.getSets().stream().filter(WorkoutSetLog::isCompleted).count();
            if (ticked > 0) {
                any = true;
                done.merge(lookup.apply(exercise).map(known -> new YearRecap.Favourite(known, null))
                        .orElseGet(() -> new YearRecap.Favourite(null, exercise.getExerciseName().strip())), ticked, Integer::sum);
            }
        }
        return any;
    }

    /** The exercise with most sets; on a tie the first by name, so it does not change from one reading to the next. */
    private static YearRecap.Favourite favourite(Map<YearRecap.Favourite, Integer> done) {
        return done.entrySet().stream()
                .min(Map.Entry.<YearRecap.Favourite, Integer>comparingByValue().reversed()
                        .thenComparing(entry -> entry.getKey().name("it")))
                .map(Map.Entry::getKey).orElse(null);
    }

    /** The written loads of these workouts, each rounded as its card rounds it; no query without workouts. */
    private long writtenLoads(UUID userId, List<UUID> sessionIds) {
        if (sessionIds.isEmpty()) {
            return 0;
        }
        long kilos = 0;
        for (Object[] row : sessions.volumesLifted(sessionIds, userId)) {
            kilos += ((BigDecimal) row[1]).setScale(0, java.math.RoundingMode.HALF_UP).longValue();
        }
        return kilos;
    }

    /**
     * How many sets each group did in a workout (22/12, the recovery figure of {@link MuscleRecovery}), by the rule of the map:
     * every ticked set is worth from a half to one against {@code bests} ({@link SetEffort}), on the main muscles full and on
     * the helping ones half, without the bonus of a record, once for a set done one side at a time, and once per round of an AMRAP. The same exercises as
     * the map: one counted in seconds or metres, or that nothing places, is left out.
     */
    Map<CatalogExercise.Muscle, Double> sets(app.myono.model.WorkoutSession session, Map<String, Double> bests) {
        Map<CatalogExercise.Muscle, Double> sets = new EnumMap<>(CatalogExercise.Muscle.class);
        work(session.getExercises(), this::exerciseOf, MuscleWork::chosen, session.getBlocks(), this::blockExercise,
                new SetBests.Measure(bests, Map.of()),
                null, (weights, done, lifted) -> count(sets, weights, done.sets()));
        return sets;
    }

    /** What an exercise or a block did: the muscles it works, the sets it counts for and the kg it lifted. */
    @FunctionalInterface
    private interface Worked {
        void accept(Map<CatalogExercise.Muscle, Double> weights, SetEffort.Done done, double lifted);
    }

    /**
     * Every exercise and every block of a workout, with the muscles it works, the sets it counts for and the kg it lifted: one
     * walk for the map and for the sets of the recovery figure. An exercise no muscle takes (counted in seconds or metres, or
     * unknown to the catalogue) comes with no muscle, no set and its written loads only, for the workout's volume.
     */
    private static void work(List<WorkoutExerciseLog> exercises,
            Function<WorkoutExerciseLog, Optional<CatalogExercise>> lookup,
            Function<WorkoutExerciseLog, Map<CatalogExercise.Muscle, Double>> unknown, List<WorkoutBlockLog> blocks,
            Function<WorkoutBlockLog, Optional<CatalogExercise>> blockLookup, SetBests.Measure bests, BigDecimal bodyKg,
            Worked worked) {
        for (WorkoutBlockLog block : blocks) {
            Optional<CatalogExercise> found = blockLookup.apply(block);
            if (found.isEmpty() || found.get().dose() != CatalogExercise.Dose.REPS) {
                continue;
            }
            double lifted = 0;
            double done = 0;
            double loadedSets = 0;
            double loadedKg = 0;
            for (WorkoutBlockRep rep : block.getReps()) {
                if (rep.isCompleted() && reps(rep) > 0) {
                    int rounds = rep.getRounds() == null || rep.getRounds() <= 0 ? 1 : rep.getRounds();
                    lifted += lifted(rep, bodyKg);
                    done += rounds;
                    if (SetEffort.loaded(rep.getPlan().weightKg())) {
                        loadedSets += rounds;
                        loadedKg += lifted(rep, null);
                    }
                }
            }
            worked.accept(weights(found.get()), new SetEffort.Done(done, loadedSets, loadedKg), lifted);
        }
        for (WorkoutExerciseLog exercise : exercises) {
            Optional<CatalogExercise> found = lookup.apply(exercise);
            boolean timed = found.isPresent() && found.get().dose() != CatalogExercise.Dose.REPS;
            Map<CatalogExercise.Muscle, Double> weights = timed ? Map.<CatalogExercise.Muscle, Double>of()
                    : found.isPresent() ? weights(found.get()) : unknown.apply(exercise);
            boolean placed = weights.values().stream().mapToDouble(Double::doubleValue).sum() > 0;
            double lifted = 0;
            int sides = exercise.isSingleLimb() ? 2 : 1;
            for (WorkoutSetLog set : exercise.getSets()) {
                if (set.isCompleted()) {
                    lifted += lifted(set, placed ? bodyKg : null) * sides;
                }
            }
            worked.accept(weights, placed ? SetEffort.done(exercise, bests, MuscleWork::reps) : SetEffort.Done.NOTHING, lifted);
        }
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
        return exerciseOf(exercise, catalog::recognised);
    }

    /** The same with the reading of a name given: a year of workouts reads each name once. */
    private Optional<CatalogExercise> exerciseOf(WorkoutExerciseLog exercise,
            Function<String, Optional<CatalogExercise>> recognised) {
        if (exercise.getCatalogId() == null && groupNamed(exercise.getMuscle()).isPresent()) {
            return Optional.empty();
        }
        return catalog.find(exercise.getCatalogId()).or(() -> recognised.apply(exercise.getExerciseName()));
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
     * The same, with the blocks of a CrossFit workout, measured against the workout itself.
     *
     * @param blockLookup the exercise of the catalogue a block names; empty leaves the block out
     */
    static Optional<MuscleMap> of(List<WorkoutExerciseLog> exercises,
            Function<WorkoutExerciseLog, Optional<CatalogExercise>> lookup,
            Function<WorkoutExerciseLog, Map<CatalogExercise.Muscle, Double>> unknown, List<WorkoutBlockLog> blocks,
            Function<WorkoutBlockLog, Optional<CatalogExercise>> blockLookup, BigDecimal bodyKg, boolean female) {
        return of(exercises, lookup, unknown, blocks, blockLookup, bodyKg, female, SetBests.Measure.NONE);
    }

    /**
     * The same, measured against the athlete's bests too.
     *
     * @param bests the strongest set and the record of each exercise by {@link ExerciseKey#slot}; one that is missing is the
     *              workout's own, and has no record to beat
     */
    static Optional<MuscleMap> of(List<WorkoutExerciseLog> exercises,
            Function<WorkoutExerciseLog, Optional<CatalogExercise>> lookup,
            Function<WorkoutExerciseLog, Map<CatalogExercise.Muscle, Double>> unknown, List<WorkoutBlockLog> blocks,
            Function<WorkoutBlockLog, Optional<CatalogExercise>> blockLookup, BigDecimal bodyKg, boolean female,
            SetBests.Measure bests) {
        Tally tally = tally(exercises, lookup, unknown, blocks, blockLookup, bodyKg, bests);
        return mapOf(tally.kg, tally.share.scores(), tally.lifted, female);
    }

    /** What a workout, or many, did: the kg of each group, what its share comes from, and the kg lifted in all. */
    private static final class Tally {
        private final Map<CatalogExercise.Muscle, Double> kg = new EnumMap<>(CatalogExercise.Muscle.class);
        private final MuscleShare share = new MuscleShare();
        private double lifted;

        /** True when a set is on a muscle, which is when there is a map to draw. */
        private boolean draws() {
            return !share.isEmpty();
        }

        private void add(Tally other) {
            other.kg.forEach((muscle, more) -> kg.merge(muscle, more, Double::sum));
            share.add(other.share);
            lifted += other.lifted;
        }
    }

    /** One walk of a workout into its tally: the map of a single one and the map of a year add up the same numbers. */
    private static Tally tally(List<WorkoutExerciseLog> exercises,
            Function<WorkoutExerciseLog, Optional<CatalogExercise>> lookup,
            Function<WorkoutExerciseLog, Map<CatalogExercise.Muscle, Double>> unknown, List<WorkoutBlockLog> blocks,
            Function<WorkoutBlockLog, Optional<CatalogExercise>> blockLookup, BigDecimal bodyKg, SetBests.Measure bests) {
        Tally tally = new Tally();
        work(exercises, lookup, unknown, blocks, blockLookup, bests, bodyKg, (weights, done, lifted) -> {
            place(tally.kg, weights, lifted);
            tally.share.add(weights, done);
            tally.lifted += lifted;
        });
        return tally;
    }

    /**
     * The map of a saved gym card done whole (21/12, Luca: «Ogni scheda memorizzata deve mostrare silouette dei muscoli
     * allenati facendola tutta»): every planned set with reps counts one, as a set of a workout at the athlete's best. A
     * hand-written exercise works the group chosen for it; one counted in seconds or metres works nothing.
     */
    public Optional<MuscleMap> ofPlan(app.myono.dto.TrainingPlanView plan, boolean female) {
        if (plan == null || plan.exercises() == null) {
            return Optional.empty();
        }
        return ofPlan(plan.exercises(), exercise -> exercise.catalogId() == null && groupNamed(exercise.muscle()).isPresent()
                ? Optional.empty()
                : catalog.find(exercise.catalogId()).or(() -> catalog.recognised(exercise.name())), female);
    }

    /**
     * The maps of the gym cards of a proposal (01/01), in their order, on the figure of the athlete's sex: null where a card draws
     * nothing. No query without cards.
     */
    @Transactional(readOnly = true)
    public List<MuscleMap> ofProposed(UUID userId, List<app.myono.dto.GymCard> cards) {
        if (cards.isEmpty()) {
            return List.of();
        }
        boolean female = users.findById(userId).map(UserAccount::getSex).orElse(null) == Sex.FEMALE;
        return cards.stream().map(card -> ofPlan(card.exercises().stream().map(MuscleWork::line).toList(),
                one -> catalog.find(one.catalogId()).or(() -> catalog.recognised(one.name())), female).orElse(null)).toList();
    }

    private static app.myono.dto.PlanExerciseView line(app.myono.dto.ScannedSchedule.ScannedExercise one) {
        return new app.myono.dto.PlanExerciseView(null, one.name(), null, one.sets() == null ? List.of() : one.sets().stream()
                .map(set -> new app.myono.dto.PlanSetView(null, (short) 0, set.reps(), set.weightKg(), null)).toList(),
                one.catalogId(), one.muscle(), one.singleLimb());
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
        MuscleShare share = new MuscleShare();
        for (app.myono.dto.PlanExerciseView exercise : exercises) {
            Optional<CatalogExercise> found = lookup.apply(exercise);
            if (found.isPresent() && found.get().dose() != CatalogExercise.Dose.REPS) {
                continue;
            }
            Map<CatalogExercise.Muscle, Double> weights = found.isPresent() ? weights(found.get())
                    : groupNamed(exercise.muscle()).map(muscle -> Map.of(muscle, 1.0)).orElse(Map.of());
            int sides = exercise.singleLimb() || found.filter(CatalogExercise::oneLimb).isPresent() ? 2 : 1;
            double lifted = 0;
            int done = 0;
            int loaded = 0;
            for (app.myono.dto.PlanSetView set : exercise.sets() == null ? List.<app.myono.dto.PlanSetView>of() : exercise.sets()) {
                int count = leadingReps(set.reps());
                done += count > 0 ? 1 : 0;
                loaded += count > 0 && SetEffort.loaded(set.weightKg()) ? 1 : 0;
                lifted += set.weightKg() == null ? 0 : set.weightKg().doubleValue() * count * sides;
            }
            place(kg, weights, lifted);
            share.add(weights, new SetEffort.Done(done, loaded, lifted));
        }
        return mapOf(kg, share.scores(), female);
    }

    /** The groups by their score, red for the one with most, beside their kg; empty when no set is placed. */
    private static Optional<MuscleMap> mapOf(Map<CatalogExercise.Muscle, Double> kg, Map<CatalogExercise.Muscle, Double> scores,
            boolean female) {
        return mapOf(kg, scores, kg.values().stream().mapToDouble(Double::doubleValue).sum(), female);
    }

    /**
     * The same with the workout's whole volume as its total (23/12, Luca: «Conta il volume più alto sempre»): what the muscles
     * took, plus the written loads of the exercises no muscle takes. The card, the page and the story read this one number.
     */
    private static Optional<MuscleMap> mapOf(Map<CatalogExercise.Muscle, Double> placed, Map<CatalogExercise.Muscle, Double> parts,
            double sum, boolean female) {
        Map<CatalogExercise.Muscle, Double> kg = listed(placed);
        Map<CatalogExercise.Muscle, Double> scores = listed(parts);
        double all = scores.values().stream().mapToDouble(Double::doubleValue).sum();
        if (all <= 0) {
            return Optional.empty();
        }
        double most = scores.values().stream().mapToDouble(Double::doubleValue).max().orElse(0);
        List<MuscleMap.Group> groups = new ArrayList<>();
        scores.entrySet().stream()
                .sorted(Map.Entry.<CatalogExercise.Muscle, Double>comparingByValue().reversed())
                .forEach(entry -> groups.add(new MuscleMap.Group(entry.getKey(), Math.round(kg.getOrDefault(entry.getKey(), 0.0)),
                        (int) Math.round(entry.getValue() * 100 / all), MuscleMap.colour(entry.getValue(), most))));
        return Optional.of(new MuscleMap(female, Math.round(sum), groups));
    }

    /** The same with the two rows of the back in one. */
    private static Map<CatalogExercise.Muscle, Double> listed(Map<CatalogExercise.Muscle, Double> parts) {
        Map<CatalogExercise.Muscle, Double> listed = new EnumMap<>(CatalogExercise.Muscle.class);
        parts.forEach((muscle, part) -> listed.merge(MuscleMap.listed(muscle), part, Double::sum));
        return listed;
    }

    /** Counts these sets on the muscles they work, for the recovery figure: whole on every main one, half on the helping ones. */
    private static void count(Map<CatalogExercise.Muscle, Double> sets, Map<CatalogExercise.Muscle, Double> weights,
            double done) {
        if (done > 0) {
            weights.forEach((muscle, weight) -> sets.merge(muscle, weight * done, Double::sum));
        }
    }

    /** Shares the kg lifted among the muscles by their weights, so those of the groups add up to the workout's volume. */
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
