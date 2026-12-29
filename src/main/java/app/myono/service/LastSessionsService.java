package app.myono.service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.ActivitySummary;
import app.myono.dto.AthleteEventView;
import app.myono.dto.AthleteNow;
import app.myono.dto.FinishedRace;
import app.myono.dto.HeartRateZone;
import app.myono.dto.LastSessionCard;
import app.myono.dto.ResultView;
import app.myono.dto.TrainingDay;
import app.myono.model.SportType;
import app.myono.repository.ActivityQueryRepository;
import app.myono.repository.WorkoutSessionRepository;

/**
 * The «Attività recenti» card's contents: the last fifteen activities, grouped by the athlete's day, newest first. The
 * page draws them five to a page, each one a fold (16/12; until then the last day open and the day before small cards).
 *
 * <p>A day, not a discipline. This was one workout — the newest of all of them — then the newest in
 * each sport, and the athlete reported the second version from his phone: three headings, one per
 * discipline, over three folds. What he asked for is the last day he trained shown whole, and the
 * day before it behind one control.
 *
 * <p>A day is how training is remembered. "Yesterday I ran" and "Wednesday I did weights and a walk"
 * are the two things somebody actually wants back from the card, and both of them are days. The
 * per-discipline version could not say either: on a Wednesday of weights and a walk it drew two
 * blocks that looked like two separate answers, and it silently dropped the second run of a day.
 *
 * <p>Here rather than in the controller because a block is four figures from four places — the
 * workout, the athlete's heart-rate zones, the coach's grade, and the sets ticked off in the tracker —
 * and a template that fetches those itself is a page that issues a query per tile.
 *
 * <p><b>And the races</b> (04/10: <i>«le gare completate devono apparire in allenamenti (rinominare in
 * attività recenti)»</i>). A race or a test that has ended is a day of the card like a workout is, with
 * its result when the athlete wrote one: the Sunday of the half marathon showed Friday's run until then,
 * because the card read the workouts table and nothing else.
 *
 * <p><b>And its run</b> (the same day: <i>«la gara e la corsa dello stesso giorno: bisogna che siano
 * collegate»</i>). The run the watch recorded is found among the workouts already read for that day
 * ({@link RaceRuns#linkedFrom}, no query), leaves the day's rows, and travels with the race: one row,
 * with the run's share and charts and, where the athlete wrote nothing, the run's figures.
 */
@Service
public class LastSessionsService {

    /**
     * How far back to look for the last day trained.
     *
     * <p>Ninety days since 16/12, so that fifteen activities fit for somebody who trains twice a week (thirty until
     * then, for two days). Without a window a single hike of last year would sit on the dashboard for ever; with one,
     * an athlete who stops training sees the card empty itself.
     */
    static final int WINDOW_DAYS = 90;

    /**
     * How many activities the card holds, races included (16/12, Luca: «elenco delle ultime 5 attività [...] paginato a 5 e
     * permette di tornare indietro alle ultime 15 attività (3 pagine in tutto)»). Until then two days.
     */
    public static final int SHOWN = 15;

    /** The activities on one page of the card. */
    public static final int A_PAGE = 5;

    /** The most rows to read: the activities shown, and no more, newest first. */
    static final int ROWS_READ = SHOWN;

    private final ActivityQueryRepository activities;
    private final WorkoutSessionRepository sessions;
    private final HeartRateZoneCalculator zones;
    private final UserService users;
    private final AthleteResultService results;
    private final AthleteClock clock;
    private final app.myono.repository.PlannedSessionRepository planned;
    private final MuscleWork muscles;
    private final app.myono.repository.TelemetryQueryRepository telemetry;
    private final app.myono.repository.WorkoutFireRepository fires;
    private final NamedSports namedSports;

    public LastSessionsService(ActivityQueryRepository activities,
            WorkoutSessionRepository sessions,
            HeartRateZoneCalculator zones, UserService users, AthleteResultService results,
            AthleteClock clock, app.myono.repository.PlannedSessionRepository planned, MuscleWork muscles,
            app.myono.repository.TelemetryQueryRepository telemetry, app.myono.repository.WorkoutFireRepository fires,
            NamedSports namedSports) {
        this.activities = activities;
        this.sessions = sessions;
        this.zones = zones;
        this.users = users;
        this.results = results;
        this.clock = clock;
        this.planned = planned;
        this.muscles = muscles;
        this.telemetry = telemetry;
        this.fires = fires;
        this.namedSports = namedSports;
    }

    /**
     * The card of one workout of the athlete, drawn as «Attività recenti» draws it - the active calories, the tonnage, the
     * muscles or the heart line - for the story that shares it (18/12, Luca: «condividere questa card dell'allenamento»).
     * Empty when the activity is not theirs.
     */
    @Transactional(readOnly = true)
    public java.util.Optional<LastSessionCard> cardOf(UUID userId, UUID activityId) {
        java.util.Optional<ActivitySummary> found = activities.findOwned(userId, activityId);
        if (found.isEmpty()) {
            return java.util.Optional.empty();
        }
        ActivitySummary workout = found.get();
        app.myono.dto.AthleteProfile profile = profileOf(userId);
        int[] zoneBounds = zoneBoundsOf(profile);
        Map<UUID, Integer> lifted = volumesIn(userId, List.of(workout));
        Map<LocalDate, List<LastSessionCard>> one = new LinkedHashMap<>();
        one.put(workout.startTime().atZone(clock.zoneOf(userId)).toLocalDate(), new ArrayList<>(List.of(new LastSessionCard(
                workout,
                zoneBounds == null ? null : workout.zoneOf(zoneBounds),
                app.myono.dto.WorkoutRating.of(workout.effectiveness()),
                workout.inAppSessionId() == null ? null : lifted.getOrDefault(workout.inAppSessionId(), 0),
                RestingMetabolism.activeKcal(workout.calories(), workout.durationSeconds(), profile)))));
        withMuscles(userId, one, profile);
        withHeart(userId, one, true);
        return java.util.Optional.of(one.values().iterator().next().get(0));
    }

    /**
     * The days of the last fifteen activities - workouts, races and tests that have ended - newest first.
     *
     * @param now    the athlete's moment, the one the whole page reads: a race of today belongs to
     *               the card once it has ended, and only the hour can say so
     * @param marked the dates the page has already read ({@code AthleteEventService.forTheDashboard}),
     *               so that the races cost no second read of the same table on the same page
     */
    @Transactional(readOnly = true)
    public List<TrainingDay> forAthlete(UUID userId, AthleteNow now, List<AthleteEventView> marked) {
        return forAthlete(userId, now, marked, profileOf(userId));
    }

    /**
     * The same card, with the profile the page has already read (15/11): the home has it once per request
     * ({@code CurrentAthlete}), and the card read the account again for the maximum and the active calories - one of
     * the two statements that took the home's Sunday past its ceiling ({@code TheHomeCountsItsQueriesIT}).
     *
     * @param profile the athlete's profile, or null when there is none: then no zones and no active calories
     */
    @Transactional(readOnly = true)
    public List<TrainingDay> forAthlete(UUID userId, AthleteNow now, List<AthleteEventView> marked,
            app.myono.dto.AthleteProfile profile) {
        Instant since = Instant.now().minus(Duration.ofDays(WINDOW_DAYS));
        // The maximum is read once for the whole card rather than per block: it is the same athlete
        // in every one of them, and the zones are derived from their profile rather than stored, so
        // correcting the maximum corrects every figure on the page at once.
        int[] zoneBounds = zoneBoundsOf(profile);
        // Their zone, for the same reason: a workout at half past midnight in Rome belongs to a day
        // they would call today, and to yesterday in UTC. Grouping by the wrong one cuts a day in
        // half and shows the halves as two.
        ZoneId zone = clock.zoneOf(userId);

        // Insertion-ordered, and the query is already newest-first, so the days come out newest
        // first and each day's workouts keep that order inside it.
        Map<LocalDate, List<LastSessionCard>> byDay = new LinkedHashMap<>();
        List<ActivitySummary> read = activities.since(userId, since, ROWS_READ);
        Map<UUID, Integer> lifted = volumesIn(userId, read);
        for (ActivitySummary workout : read) {
            LocalDate day = workout.startTime().atZone(zone).toLocalDate();
            byDay.computeIfAbsent(day, key -> new ArrayList<>()).add(new LastSessionCard(
                    workout,
                    zoneBounds == null ? null : workout.zoneOf(zoneBounds),
                    // Il voto scritto prima del 02/12, se c'è: da allora non se ne chiedono più (Luca: «voto non si calcola
                    // più»), e al suo posto sull'allenamento in cima c'è «Valuta questo allenamento».
                    app.myono.dto.WorkoutRating.of(workout.effectiveness()),
                    workout.inAppSessionId() == null ? null : lifted.getOrDefault(workout.inAppSessionId(), 0),
                    RestingMetabolism.activeKcal(workout.calories(), workout.durationSeconds(), profile)));
        }

        boolean female = profile != null && profile.sex() == app.myono.model.Sex.FEMALE;
        withMuscles(userId, byDay, profile);
        withHeart(userId, byDay);
        withSport(userId, byDay, female);
        withFires(userId, byDay);

        // The races and tests that have ended inside the same window, by their day.
        Map<LocalDate, List<AthleteEventView>> racesByDay = new LinkedHashMap<>();
        for (AthleteEventView race : withoutCalledOffTests(userId, finishedRaces(marked, now, overToday(userId, marked, byDay, zone)), byDay, zone)) {
            racesByDay.computeIfAbsent(race.eventOn(), key -> new ArrayList<>()).add(race);
        }

        // The days of either, newest first, as far as SHOWN activities go (cut below, once the races have taken their run).
        TreeSet<LocalDate> days = new TreeSet<>(Comparator.reverseOrder());
        days.addAll(byDay.keySet());
        days.addAll(racesByDay.keySet());
        List<LocalDate> shown = List.copyOf(days);

        // The results of the races drawn, in one query, and none when no race is drawn.
        List<UUID> drawn = shown.stream()
                .flatMap(day -> racesByDay.getOrDefault(day, List.of()).stream())
                .map(AthleteEventView::id)
                .toList();
        Map<UUID, ResultView> written = results.byEvent(userId, drawn);

        List<TrainingDay> drawnDays = new ArrayList<>();
        for (LocalDate day : shown) {
            List<LastSessionCard> sessions = new ArrayList<>(byDay.getOrDefault(day, List.of()));
            List<FinishedRace> races = new ArrayList<>();
            for (AthleteEventView race : racesByDay.getOrDefault(day, List.of())) {
                ActivitySummary linked = RaceRuns.linkedFrom(race,
                        sessions.stream().map(LastSessionCard::activity).toList(), zone);
                LastSessionCard run = sessions.stream()
                        .filter(card -> linked != null && card.activity().id().equals(linked.id()))
                        .findFirst().orElse(null);
                // The run is the race now: one row, not two. A second race of the same day cannot take
                // the same run, because it has already left the list it is looked for in.
                sessions.remove(run);
                races.add(finished(race, written.get(race.id()), zoneBounds, run, female));
            }
            drawnDays.add(new TrainingDay(day, List.copyOf(sessions), List.copyOf(races)));
        }
        return upTo(drawnDays, SHOWN);
    }

    /** The days cut at {@code most} activities, races first on their day as the card draws them. */
    static List<TrainingDay> upTo(List<TrainingDay> days, int most) {
        List<TrainingDay> kept = new ArrayList<>();
        int left = most;
        for (TrainingDay day : days) {
            if (left <= 0) {
                break;
            }
            List<FinishedRace> races = day.races().stream().limit(left).toList();
            left -= races.size();
            List<LastSessionCard> sessions = day.sessions().stream().limit(Math.max(0, left)).toList();
            left -= sessions.size();
            kept.add(new TrainingDay(day.day(), sessions, races));
        }
        return kept;
    }

    /** Today's races with their run among the workouts already read, or with a result: a query only with a race today. */
    private java.util.Set<UUID> overToday(UUID userId, List<AthleteEventView> marked, Map<LocalDate, List<LastSessionCard>> byDay,
            ZoneId zone) {
        List<AthleteEventView> today = marked == null ? List.of() : marked.stream()
                .filter(event -> event.isToday() && event.kind() != null && event.kind().canHaveAResult()).toList();
        if (today.isEmpty()) {
            return java.util.Set.of();
        }
        java.util.Set<UUID> over = new java.util.HashSet<>(
                results.byEvent(userId, today.stream().map(AthleteEventView::id).toList()).keySet());
        today.stream().filter(race -> RaceRuns.hasBeenRun(race, byDay.getOrDefault(race.eventOn(), List.of()).stream()
                .map(LastSessionCard::activity).toList(), zone)).map(AthleteEventView::id).forEach(over::add);
        return over;
    }

    /**
     * The races and tests among the marked dates that have ended by now, inside the card's window.
     *
     * <p>At nine in the morning of race day the half marathon is still ahead; it is what the athlete did today once its run
     * has arrived or its result is written ({@code overToday}).
     */
    static List<AthleteEventView> finishedRaces(List<AthleteEventView> marked, AthleteNow now, java.util.Set<UUID> overToday) {
        if (marked == null || now == null) {
            return List.of();
        }
        LocalDate oldest = now.today().minusDays(WINDOW_DAYS);
        return marked.stream()
                .filter(event -> event.kind() != null && event.kind().canHaveAResult())
                .filter(event -> event.eventOn() != null && !event.eventOn().isBefore(oldest))
                .filter(event -> event.isPast() || overToday.contains(event.id()))
                .toList();
    }

    /**
     * Without the tests called off with their session (14/11, Luca: «Ho già risposto che il test di forza non l'ho fatto, perché
     * rimane quello?»). Said «non l'ho fatto», the session of the test's day is skipped and the result card at the top goes away
     * ({@link RacesWaitingForAResult#waitingFor}); this card kept the test as the last session, with «Com'è andata? Da
     * scrivere». The rule is the Home's and the coach's ({@link CoachNudges#isCalledOff}), and a test whose own workout is on its
     * day stays: then it was done, even with the session skipped (called off in the morning, done in the evening). And so does a
     * test whose result the athlete has written: {@code waitingFor} only ever looks at tests without one, and a test done anyway
     * and written by hand would have left the card with its result (independent review, 14/11). The sessions are read once, and
     * only when there is a finished test; the results of the tests called off, once, and only when there is one.
     */
    private List<AthleteEventView> withoutCalledOffTests(UUID userId, List<AthleteEventView> finished,
            Map<LocalDate, List<LastSessionCard>> byDay, ZoneId zone) {
        List<AthleteEventView> tests = finished.stream()
                .filter(event -> event.kind() == app.myono.model.EventKind.TEST).toList();
        if (tests.isEmpty()) {
            return finished;
        }
        LocalDate from = tests.stream().map(AthleteEventView::eventOn).min(Comparator.naturalOrder()).orElseThrow();
        LocalDate to = tests.stream().map(AthleteEventView::eventOn).max(Comparator.naturalOrder()).orElseThrow();
        List<app.myono.model.PlannedSession> ofTheDays = planned.between(userId, from, to);
        List<UUID> off = tests.stream().filter(event -> CoachNudges.isCalledOff(event.sport(), ofTheDays.stream()
                        .filter(one -> event.eventOn().equals(one.getPlannedOn())).toList()))
                .filter(event -> RaceRuns.linkedFrom(event, byDay.getOrDefault(event.eventOn(), List.of()).stream()
                        .map(LastSessionCard::activity).toList(), zone) == null)
                .map(AthleteEventView::id).toList();
        if (off.isEmpty()) {
            return finished;
        }
        java.util.Set<UUID> withAResult = results.byEvent(userId, off).keySet();
        return finished.stream().filter(event -> !off.contains(event.id()) || withAResult.contains(event.id())).toList();
    }

    /** One race as the card draws it: its result, its run, and the zone of the average it shows. */
    private static FinishedRace finished(AthleteEventView race, ResultView result, int[] zoneBounds,
            LastSessionCard run, boolean female) {
        Short averageHeartRate = new FinishedRace(race, result, null, run).heartRate();
        SportType sport = race.sport() == null ? SportType.OTHER : race.sport();
        return new FinishedRace(race, result,
                HeartRateZone.numberOf(averageHeartRate == null ? null : averageHeartRate.intValue(), zoneBounds), run,
                run != null ? null : MuscleWork.ofSport(MuscleWork.worked(sport), female));
    }

    /** Il profilo, per le calorie attive; null se non si legge, e allora le attive non si dicono. */
    private app.myono.dto.AthleteProfile profileOf(UUID userId) {
        try {
            return users.getProfile(userId);
        } catch (RuntimeException noProfile) {
            return null;
        }
    }

    /** The zone floors for this athlete's own maximum, or null when they have not given one (or there is no profile). */
    private int[] zoneBoundsOf(app.myono.dto.AthleteProfile profile) {
        Integer maxHr = profile == null ? null : profile.effectiveMaxHr();
        return maxHr == null ? null : zones.zoneBounds(maxHr);
    }

    /**
     * Il tonnellaggio di ogni seduta tracciata qui fra quelle lette, arrotondato al chilo, in una lettura sola (16/12: con
     * quindici attività sulla carta, una query per riga). Al chilo perché è quello che si legge: «9.480 kg».
     */
    private Map<UUID, Integer> volumesIn(UUID userId, List<ActivitySummary> read) {
        List<UUID> tracked = read.stream().map(ActivitySummary::inAppSessionId).filter(java.util.Objects::nonNull).toList();
        if (tracked.isEmpty()) {
            return Map.of();
        }
        Map<UUID, Integer> volumes = new java.util.HashMap<>();
        for (Object[] row : sessions.volumesLifted(tracked, userId)) {
            volumes.put((UUID) row[0], ((java.math.BigDecimal) row[1]).setScale(0, java.math.RoundingMode.HALF_UP).intValue());
        }
        return volumes;
    }

    /** The flames the athlete's followers gave the workouts drawn (14/12), in one read for the whole card. */
    private void withFires(UUID userId, Map<LocalDate, List<LastSessionCard>> byDay) {
        List<UUID> ids = byDay.values().stream().flatMap(List::stream).map(card -> card.activity().id()).toList();
        if (ids.isEmpty()) {
            return;
        }
        Map<UUID, app.myono.dto.WorkoutFires> given = fires.of(userId, ids);
        if (given.isEmpty()) {
            return;
        }
        byDay.replaceAll((day, cards) -> cards.stream()
                .map(card -> given.containsKey(card.activity().id()) ? card.withFires(given.get(card.activity().id())) : card)
                .collect(java.util.stream.Collectors.toCollection(ArrayList::new)));
    }

    /**
     * The heart-rate lines of the workouts without a muscle map of their exercises, in one read for the whole card (13/12: the
     * line in a tile, like the silhouettes of a gym workout). Since 22/12 of a gym workout from a watch too, whose row had
     * neither. Never read per block.
     */
    private void withHeart(UUID userId, Map<LocalDate, List<LastSessionCard>> byDay) {
        withHeart(userId, byDay, false);
    }

    /**
     * The heart line, for the gym too when asked: the story's card shows it in its empty cell (18/12, Luca: «Quando c'è
     * battito deve mostrarlo nella parte vuota della scheda»); the home's gym tiles have the muscles there.
     */
    private void withHeart(UUID userId, Map<LocalDate, List<LastSessionCard>> byDay, boolean gymToo) {
        List<UUID> moving = byDay.values().stream().flatMap(List::stream)
                .filter(card -> gymToo || !card.isGym() || card.muscles() == null)
                .map(card -> card.activity().id())
                .toList();
        if (moving.isEmpty()) {
            return;
        }
        Map<UUID, List<app.myono.dto.HeartPreview.Slice>> read = telemetry.heartSlicesOf(userId, moving);
        if (read.isEmpty()) {
            return;
        }
        byDay.replaceAll((day, cards) -> cards.stream()
                .map(card -> {
                    var slices = read.get(card.activity().id());
                    return slices == null ? card : card.withHeart(app.myono.dto.HeartPreview.of(slices));
                })
                .collect(java.util.stream.Collectors.toCollection(ArrayList::new)));
    }

    /**
     * The silhouette of what its sport works, for the workouts with neither a heart line nor a map of their exercises (22/12,
     * Luca: «Attività recenti deve sempre mostrare battito o silouette»). No query, but one for the sports the athlete wrote in
     * «Altro», when there is one among them.
     */
    private void withSport(UUID userId, Map<LocalDate, List<LastSessionCard>> byDay, boolean female) {
        List<String> names = byDay.values().stream().flatMap(List::stream).filter(LastSessionsService::isBare)
                .map(LastSessionCard::activity).filter(LastSessionsService::isNamed).map(ActivitySummary::title)
                .filter(java.util.Objects::nonNull).toList();
        Map<String, SportLoad> named = names.isEmpty() ? Map.of() : namedSports.of(userId, names);
        byDay.replaceAll((day, cards) -> cards.stream().map(card -> {
            if (!isBare(card)) {
                return card;
            }
            ActivitySummary done = card.activity();
            SportLoad read = isNamed(done) ? NamedSports.readFor(named, done.title()) : null;
            return card.withSport(MuscleWork.ofSport(
                    read != null ? MuscleWork.worked(read) : MuscleWork.worked(SportType.normalize(done.sportType())), female));
        }).collect(java.util.stream.Collectors.toCollection(ArrayList::new)));
    }

    private static boolean isBare(LastSessionCard card) {
        return card.muscles() == null && card.heart() == null;
    }

    private static boolean isNamed(ActivitySummary done) {
        return NamedSports.namedByTheAthlete(done.sportType(), done.source());
    }

    /**
     * The muscle maps of the gym workouts done here, in one read for the whole card (13/12: the silhouettes in place of
     * the tonnage). Read for the days drawn only - at most two - never per block.
     */
    private void withMuscles(UUID userId, Map<LocalDate, List<LastSessionCard>> byDay,
            app.myono.dto.AthleteProfile profile) {
        List<UUID> gym = byDay.values().stream().flatMap(List::stream)
                .filter(card -> card.liftsMuscles() && card.activity().inAppSessionId() != null)
                .map(card -> card.activity().inAppSessionId())
                .toList();
        if (gym.isEmpty()) {
            return;
        }
        Map<UUID, app.myono.dto.MuscleMap> maps = muscles.ofSessions(userId, gym,
                profile == null ? null : profile.weightKg(),
                profile != null && profile.sex() == app.myono.model.Sex.FEMALE);
        byDay.replaceAll((day, cards) -> cards.stream()
                .map(card -> card.activity().inAppSessionId() == null ? card
                        : card.withMuscles(maps.get(card.activity().inAppSessionId())))
                .collect(java.util.stream.Collectors.toCollection(ArrayList::new)));
    }
}
