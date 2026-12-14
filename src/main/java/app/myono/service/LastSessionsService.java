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
import app.myono.repository.ActivityQueryRepository;
import app.myono.repository.WorkoutSessionRepository;

/**
 * The last-session card's contents: the last day the athlete trained, and the day before it.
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
     * <p>Thirty days. Without a window a single hike in April would sit on the dashboard for ever
     * under "last session", which is the opposite of what the card is for; with one, an athlete who
     * stops training sees the card empty itself rather than keep showing a month-old day as though
     * it were news.
     */
    static final int WINDOW_DAYS = 30;

    /**
     * How many days to draw.
     *
     * <p>Two: the last one and the one before it, which is exactly what was asked for. Any more and
     * the card stops being "what did I just do" and becomes the history page that is already one tap
     * below it.
     */
    static final int DAYS_SHOWN = 2;

    /**
     * The most rows to read before grouping.
     *
     * <p>A guard, not a page size. Two days of training is a handful of rows; this only bites for an
     * athlete who logged dozens in a single day, and it bites by truncating that day rather than by
     * failing. Read generously enough that the second day is always complete.
     */
    static final int ROWS_READ = 40;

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

    public LastSessionsService(ActivityQueryRepository activities,
            WorkoutSessionRepository sessions,
            HeartRateZoneCalculator zones, UserService users, AthleteResultService results,
            AthleteClock clock, app.myono.repository.PlannedSessionRepository planned, MuscleWork muscles,
            app.myono.repository.TelemetryQueryRepository telemetry, app.myono.repository.WorkoutFireRepository fires) {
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
    }

    /**
     * The last day the athlete trained or raced and the one before it, newest first.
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
        for (ActivitySummary workout : activities.since(userId, since, ROWS_READ)) {
            LocalDate day = workout.startTime().atZone(zone).toLocalDate();
            if (!byDay.containsKey(day) && byDay.size() == DAYS_SHOWN) {
                // A third day. Everything after it is older still, so there is nothing left to read.
                break;
            }
            byDay.computeIfAbsent(day, key -> new ArrayList<>()).add(new LastSessionCard(
                    workout,
                    zoneBounds == null ? null : workout.zoneOf(zoneBounds),
                    // Il voto scritto prima del 02/12, se c'è: da allora non se ne chiedono più (Luca: «voto non si calcola
                    // più»), e al suo posto sull'allenamento in cima c'è «Valuta questo allenamento».
                    app.myono.dto.WorkoutRating.of(workout.effectiveness()),
                    volumeIn(userId, workout),
                    RestingMetabolism.activeKcal(workout.calories(), workout.durationSeconds(), profile)));
        }

        withMuscles(userId, byDay, profile);
        withHeart(userId, byDay);
        withFires(userId, byDay);

        // The races and tests that have ended inside the same window, by their day.
        Map<LocalDate, List<AthleteEventView>> racesByDay = new LinkedHashMap<>();
        for (AthleteEventView race : withoutCalledOffTests(userId, finishedRaces(marked, now), byDay, zone)) {
            racesByDay.computeIfAbsent(race.eventOn(), key -> new ArrayList<>()).add(race);
        }

        // The two newest days of either. The third workout day was never read, and it cannot be one
        // of the two: there are already two newer days than it.
        TreeSet<LocalDate> days = new TreeSet<>(Comparator.reverseOrder());
        days.addAll(byDay.keySet());
        days.addAll(racesByDay.keySet());
        List<LocalDate> shown = days.stream().limit(DAYS_SHOWN).toList();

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
                races.add(finished(race, written.get(race.id()), zoneBounds, run));
            }
            drawnDays.add(new TrainingDay(day, List.copyOf(sessions), List.copyOf(races)));
        }
        return drawnDays;
    }

    /**
     * The races and tests among the marked dates that have ended by now, inside the card's window.
     *
     * <p>Ended by the hour and not by the date, as everywhere a race is "over" on this page
     * ({@link AthleteEventView#hasEndedBy}): at nine in the morning of race day the half marathon is
     * still ahead, and at nine in the evening it is what the athlete did today.
     */
    static List<AthleteEventView> finishedRaces(List<AthleteEventView> marked, AthleteNow now) {
        if (marked == null || now == null) {
            return List.of();
        }
        LocalDate oldest = now.today().minusDays(WINDOW_DAYS);
        java.time.LocalDateTime moment = now.moment().toLocalDateTime();
        return marked.stream()
                .filter(event -> event.kind() != null && event.kind().canHaveAResult())
                .filter(event -> event.eventOn() != null && !event.eventOn().isBefore(oldest))
                .filter(event -> event.hasEndedBy(moment))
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
            LastSessionCard run) {
        Short averageHeartRate = new FinishedRace(race, result, null, run).heartRate();
        return new FinishedRace(race, result,
                HeartRateZone.numberOf(averageHeartRate == null ? null : averageHeartRate.intValue(), zoneBounds), run);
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
     * Il tonnellaggio della seduta, arrotondato al chilo.
     *
     * <p>Al chilo perché e' quello che si legge: «9.480 kg» e non «9.480,25». I mezzi chili dei
     * manubri contano nella somma e spariscono solo quando la si stampa.
     *
     * <p>Null per un allenamento che non e' una seduta tracciata qui: un'ora di corsa non ha un
     * tonnellaggio, e zero direbbe che ne ha uno pari a zero.
     */
    private Integer volumeIn(UUID userId, ActivitySummary workout) {
        if (workout.inAppSessionId() == null) {
            return null;
        }
        java.math.BigDecimal lifted = sessions.volumeLifted(workout.inAppSessionId(), userId);
        return lifted == null ? 0
                : lifted.setScale(0, java.math.RoundingMode.HALF_UP).intValue();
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
     * The heart-rate lines of the workouts that are not gym sessions, in one read for the whole card (13/12: the line in a
     * tile, like the silhouettes of a gym workout). Read for the days drawn only, never per block.
     */
    private void withHeart(UUID userId, Map<LocalDate, List<LastSessionCard>> byDay) {
        List<UUID> moving = byDay.values().stream().flatMap(List::stream)
                .filter(card -> !card.isGym())
                .map(card -> card.activity().id())
                .toList();
        if (moving.isEmpty()) {
            return;
        }
        Map<UUID, List<app.myono.repository.TelemetryQueryRepository.Sample>> read = telemetry.heartRatesOf(userId, moving);
        if (read.isEmpty()) {
            return;
        }
        byDay.replaceAll((day, cards) -> cards.stream()
                .map(card -> {
                    var samples = read.get(card.activity().id());
                    return samples == null ? card : card.withHeart(app.myono.dto.HeartPreview.of(
                            samples.stream().map(app.myono.repository.TelemetryQueryRepository.Sample::offsetSeconds).toList(),
                            samples.stream().map(app.myono.repository.TelemetryQueryRepository.Sample::value).toList()));
                })
                .collect(java.util.stream.Collectors.toCollection(ArrayList::new)));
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
