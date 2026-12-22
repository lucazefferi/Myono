package app.myono.service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.CatalogExercise.Muscle;
import app.myono.dto.RecoveryFigure;
import app.myono.model.Activity;
import app.myono.model.PlannedSession;
import app.myono.model.SportType;
import app.myono.model.WorkoutSession;
import app.myono.repository.ActivityRepository;
import app.myono.repository.ActivitySourceRepository;
import app.myono.repository.DomsRepository;
import app.myono.repository.PlannedSessionRepository;
import app.myono.repository.WorkoutSessionRepository;

/**
 * How recovered each muscle group is, for the silhouette of the Vetro home (22/12, Luca): a workout loads its groups with their
 * sets, and the load fades to nothing in 48 hours on the big ones and 36 on the small ones («Muscolo grande 48 ore, piccolo
 * 36»), a straight line from the end of the workout; two workouts close together add up.
 *
 * <p>The sets are those of the exercises ({@link MuscleWork#sets}). A run, a swim or a ride has none, so they are estimated
 * from its minutes ({@link #estimated}): those numbers are a first estimate and wait for Davide. The DOMS of today keep a group lit
 * whatever the hours say, and the pains and the injuries are the ones every coach reads ({@link OpenInjuries#hurting}).
 *
 * <p>Java only, no model, and a fixed number of reads of the last two days and a half.
 */
@Service
public class MuscleRecovery {

    /** The sets that colour a group in full. */
    static final double FULL = 10;

    static final Duration BIG = Duration.ofHours(48);
    static final Duration SMALL = Duration.ofHours(36);

    private static final Set<Muscle> BIG_GROUPS = EnumSet.of(Muscle.QUADRICEPS, Muscle.HAMSTRINGS, Muscle.GLUTES, Muscle.LATS,
            Muscle.MIDDLE_BACK, Muscle.LOWER_BACK, Muscle.CHEST);

    /** What a group the athlete says is sore keeps at least. */
    static final double SORE = .7;

    /** Below this a group is recovered: a trace of colour would only look like a stain. */
    static final double LEAST = .05;

    /** What a session the plan counts as hard weighs more, where the sets are estimated. */
    static final double HARD = 1.5;

    /** How long before the window a workout that ends inside it may have started. */
    private static final Duration LONGEST = Duration.ofHours(12);

    private static final Map<Muscle, Double> RUN = Map.of(Muscle.CALVES, .35, Muscle.QUADRICEPS, .25, Muscle.HAMSTRINGS, .2,
            Muscle.GLUTES, .2);
    private static final Map<Muscle, Double> HILLS = Map.of(Muscle.QUADRICEPS, .5, Muscle.CALVES, .2, Muscle.HAMSTRINGS, .15,
            Muscle.GLUTES, .15);
    private static final Map<Muscle, Double> SWIM = Map.of(Muscle.LATS, .35, Muscle.SHOULDERS, .3, Muscle.TRICEPS, .2,
            Muscle.CHEST, .15);
    private static final Map<Muscle, Double> CORE = Map.of(Muscle.ABDOMINALS, .6, Muscle.LOWER_BACK, .4);
    private static final Map<Muscle, Double> WHOLE = Map.of(Muscle.QUADRICEPS, .25, Muscle.GLUTES, .2, Muscle.HAMSTRINGS, .15,
            Muscle.SHOULDERS, .15, Muscle.LATS, .15, Muscle.ABDOMINALS, .1);

    private final ActivityRepository activities;
    private final ActivitySourceRepository sources;
    private final WorkoutSessionRepository sessions;
    private final PlannedSessionRepository planned;
    private final DomsRepository doms;
    private final MuscleWork work;
    private final OpenInjuries injuries;
    private final NamedSports namedSports;

    public MuscleRecovery(ActivityRepository activities, ActivitySourceRepository sources, WorkoutSessionRepository sessions,
            PlannedSessionRepository planned, DomsRepository doms, MuscleWork work, OpenInjuries injuries,
            NamedSports namedSports) {
        this.activities = activities;
        this.sources = sources;
        this.sessions = sessions;
        this.planned = planned;
        this.doms = doms;
        this.work = work;
        this.injuries = injuries;
        this.namedSports = namedSports;
    }

    /** What one workout did: its sets by group, and when it ended. */
    record Done(Map<Muscle, Double> sets, Instant end) {
    }

    /** The silhouette of this athlete now. */
    @Transactional(readOnly = true)
    public RecoveryFigure of(UUID userId, boolean female, LocalDate today, Instant now) {
        Instant from = now.minus(BIG).minus(LONGEST);
        List<Activity> recent = activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(userId, from, now);
        List<Done> done = new ArrayList<>();
        if (!recent.isEmpty()) {
            Map<UUID, UUID> behind = sources.sessionsBehind(userId, from, now);
            Map<UUID, WorkoutSession> gym = behind.isEmpty() ? Map.of()
                    : sessions.findByUserIdAndIdIn(userId, behind.values()).stream()
                            .collect(Collectors.toMap(WorkoutSession::getId, session -> session));
            Set<UUID> hard = planned.findByUserIdAndDoneActivityIdIn(userId, recent.stream().map(Activity::getId).toList())
                    .stream().filter(session -> Boolean.TRUE.equals(session.getHard()))
                    .map(PlannedSession::getDoneActivityId).collect(Collectors.toSet());
            Map<String, SportLoad> named = named(userId, recent);
            for (Activity activity : recent) {
                UUID behindIt = behind.get(activity.getId());
                WorkoutSession session = behindIt == null ? null : gym.get(behindIt);
                Map<Muscle, Double> sets = session == null ? Map.of() : work.sets(session);
                done.add(new Done(sets.isEmpty() ? estimated(activity, hard.contains(activity.getId()), named) : sets,
                        activity.getStartTime().plusSeconds(Objects.requireNonNullElse(activity.getDurationSeconds(), 0))));
            }
        }
        Set<Muscle> sore = PainAdaptation.Sore.of(doms.openFor(userId), today)
                .map(open -> RecoveryFigure.of(open.parts())).orElse(Set.of());
        return figure(female, done, sore, injuries.hurting(userId, today).stream()
                .map(hurt -> new RecoveryFigure.Sore(hurt.area(), hurt.side(), hurt.intensity(), hurt.injury())).toList(), now);
    }

    /** The silhouette from the workouts, the sore groups and the places that hurt. */
    static RecoveryFigure figure(boolean female, List<Done> done, Set<Muscle> sore, List<RecoveryFigure.Sore> sores,
            Instant now) {
        Map<Muscle, Double> left = new EnumMap<>(Muscle.class);
        Map<Muscle, Instant> ready = new EnumMap<>(Muscle.class);
        for (Done workout : done) {
            workout.sets().forEach((muscle, sets) -> {
                Duration recovery = BIG_GROUPS.contains(muscle) ? BIG : SMALL;
                Instant recovered = workout.end().plus(recovery);
                if (sets > 0 && recovered.isAfter(now)) {
                    double part = Math.min(1, Duration.between(now, recovered).toSeconds() / (double) recovery.toSeconds());
                    left.merge(muscle, sets * part, Double::sum);
                    ready.merge(muscle, recovered, (one, other) -> one.isAfter(other) ? one : other);
                }
            });
        }
        List<RecoveryFigure.Load> loads = new ArrayList<>();
        for (Muscle muscle : Muscle.values()) {
            double share = Math.min(1, left.getOrDefault(muscle, 0.0) / FULL);
            boolean isSore = sore.contains(muscle);
            if (isSore || share >= LEAST) {
                Instant when = ready.get(muscle);
                loads.add(new RecoveryFigure.Load(muscle, isSore ? Math.max(SORE, share) : share,
                        when == null ? null : onTheHalfHour(when), isSore));
            }
        }
        loads.sort(Comparator.comparingDouble(RecoveryFigure.Load::share).reversed());
        return new RecoveryFigure(female, loads, sores);
    }

    /** Rounded up: «pronti gio 7:00» is read as a time to plan by, and 6:47 promises a precision nobody has. */
    static Instant onTheHalfHour(Instant when) {
        long step = Duration.ofMinutes(30).toSeconds();
        return Instant.ofEpochSecond(Math.ceilDiv(when.getEpochSecond(), step) * step);
    }

    private Map<Muscle, Double> estimated(Activity activity, boolean hard, Map<String, SportLoad> named) {
        Integer moving = activity.getMovingTimeSeconds() != null ? activity.getMovingTimeSeconds() : activity.getDurationSeconds();
        double minutes = moving == null ? 0 : moving / 60.0 * (hard ? HARD : 1);
        SportLoad read = NamedSports.namedByTheAthlete(activity.getSportType(), activity.getSource())
                ? NamedSports.readFor(named, activity.getTitle()) : null;
        BigDecimal climb = activity.getElevationGainMeters();
        return read != null ? estimated(read, minutes)
                : estimated(SportType.normalize(activity.getSportType()), minutes, climb == null ? 0 : climb.doubleValue());
    }

    /**
     * The sets a workout without exercises is worth: a run one every ten minutes, shared among the legs. A walk recovers more than
     * it loads, and a class or a gym workout from a watch does not say what it worked, so they colour nothing. An unknown sport
     * counts as a run, as everywhere (09/11), and a Hyrox, an obstacle race or a CrossFit class works the whole body.
     */
    static Map<Muscle, Double> estimated(SportType sport, double minutes, double climb) {
        return switch (sport) {
            case RUNNING, OTHER -> shared(RUN, minutes / 10);
            case TRAIL -> shared(HILLS, minutes / 10);
            case CYCLING -> shared(RUN, minutes / 20);
            case HIKING -> minutes >= 120 && climb >= 500 ? shared(HILLS, minutes / 20) : Map.of();
            case SWIMMING -> shared(SWIM, minutes / 10);
            case HYROX, OCR, CROSSFIT -> shared(WHOLE, minutes / 5);
            case WALKING, STRENGTH, TRAINING -> Map.of();
        };
    }

    /** The same for a sport the athlete wrote, from the three regions its name was read to load. */
    static Map<Muscle, Double> estimated(SportLoad read, double minutes) {
        Map<Muscle, Double> sets = new EnumMap<>(Muscle.class);
        if (read.lower() != null) {
            shared(RUN, minutes / 10).forEach((muscle, count) -> sets.merge(muscle, count, Double::sum));
        }
        if (read.upper() != null) {
            shared(SWIM, minutes / 10).forEach((muscle, count) -> sets.merge(muscle, count, Double::sum));
        }
        if (read.core() != null) {
            shared(CORE, minutes / 10).forEach((muscle, count) -> sets.merge(muscle, count, Double::sum));
        }
        return sets;
    }

    private static Map<Muscle, Double> shared(Map<Muscle, Double> shares, double sets) {
        return shares.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey, share -> share.getValue() * sets));
    }

    /** What the names of the sports the athlete wrote load, in one read, and none when there are none. */
    private Map<String, SportLoad> named(UUID userId, List<Activity> recent) {
        List<String> names = recent.stream()
                .filter(activity -> NamedSports.namedByTheAthlete(activity.getSportType(), activity.getSource()))
                .map(Activity::getTitle).filter(Objects::nonNull).toList();
        return names.isEmpty() ? Map.of() : namedSports.of(userId, names);
    }
}
