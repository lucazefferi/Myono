package app.hybrx.service;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import app.hybrx.dto.NewActivity;
import app.hybrx.model.Activity;
import app.hybrx.repository.ActivityRepository;
import app.hybrx.repository.ActivitySourceRepository;

/**
 * One workout, one row, however many places recorded it.
 *
 * <p>An athlete finishes a gym session in the application: a row is written. An hour later Strava
 * syncs the same session: a second row. It was reported as seeing the workout twice in the history,
 * and that is the least of it. {@code WeekProgressRepository} counts {@code count(*)} and sums
 * {@code distance_m} across these rows, so a duplicated session is <em>two sessions and twice the
 * distance</em> in the week's totals — and those totals feed the acute:chronic ratio, the readiness
 * ring, the gaps on the "what now" card, and the seven-day block that goes into every coach prompt.
 * The coach was reading a week the athlete had not trained, and advising rest for work never done.
 *
 * <p><b>Merging on the way in, not filtering on the way out.</b> The alternative was a flag on the
 * duplicate and a {@code WHERE} clause on every read. There are fourteen queries over this table, and
 * a rule applied to thirteen of them is the version an athlete finds — this codebase has already
 * shipped that shape of bug twice. Merging leaves one row, so every existing query is correct without
 * being touched.
 *
 * <p><b>Which row survives.</b> The one already on file, always, enriched with whatever the newcomer
 * measured and it lacks. That is not a preference for the older record: it is what keeps the workout's
 * identity stable. An in-app session's activity carries the session id in {@code external_id}, and
 * that link is how the card finds the sets the athlete ticked off — a merge that replaced the row
 * would silently drop them. So the row stays and the numbers improve, which is exactly the request:
 * show the more complete summary, not both.
 *
 * <p><b>Measured beats estimated.</b> A field the surviving row is missing is filled. A field it has
 * is left alone with one exception: calories, where an in-app row holds our own MET estimate and a
 * provider row holds something a device measured. {@code DailyEnergyService} already distinguishes
 * the two, and a measurement is the better answer.
 *
 * <p><b>What this deliberately does not do: collapse two workouts of one sport on one day.</b> It
 * was tried, for a real reason — a hand-written entry is stamped when it was typed, so a run done at
 * 18:30 and written down at 21:29 is three hours from its own recording and the window below cannot
 * see them as one. Matching those on the day instead of the minute fixed that case and broke a
 * better one: <i>"più allenamenti dello stesso tipo in un giorno contano come uno ma non devono
 * fondersi"</i>. Two runs in a day are two runs, they belong in the history separately, and no
 * heuristic here is entitled to decide otherwise.
 *
 * <p>So the double-counting that started all this is fixed where it belongs — in the counting. A
 * week's target of three runs is measured in {@code ActivityQueryRepository.weekTotalsBySportSince}
 * over the <em>days</em> the athlete ran, not the rows in this table, so two runs on Tuesday are one
 * session against the plan and two entries in the history. Which is what they are.
 */
@Service
public class DuplicateWorkoutMerge {

    private static final Logger log = LoggerFactory.getLogger(DuplicateWorkoutMerge.class);

    /**
     * How far apart two starts can be and still be one workout.
     *
     * <p>Twenty minutes. A phone's clock, a watch's clock and a provider's idea of when a session
     * began routinely differ by a few minutes, and Strava timestamps a gym session from when the
     * recording started rather than when the athlete pressed start here. Twenty absorbs that.
     *
     * <p>It is also short enough to be safe in the other direction. Two genuinely different sessions
     * beginning inside the same twenty minutes is not a training pattern; a run at 07:00 and weights
     * at 07:15 would be, which is why the sport has to match as well.
     */
    static final Duration SAME_WORKOUT_WINDOW = Duration.ofMinutes(20);



    private final ActivityRepository activities;
    private final ActivitySourceRepository sources;

    public DuplicateWorkoutMerge(ActivityRepository activities, ActivitySourceRepository sources) {
        this.activities = activities;
        this.sources = sources;
    }

    /**
     * Folds an incoming import into an activity already on file, when they are the same workout.
     *
     * @return the id of the surviving activity, or null when this is a workout we have not seen and
     *         the caller should store it normally
     */
    public UUID mergeInto(UUID userId, NewActivity incoming) {
        Instant start = incoming.startTime();
        if (start == null) {
            return null;
        }

        // Nearest first, chosen here rather than in an ORDER BY. The query that sorted by distance
        // from this instant was SQL wearing JPQL's clothes, Hibernate rejected it while building the
        // context, and the application stopped starting - in production, where it was found. This is
        // arithmetic over a handful of rows and it belongs where it can be tested without a database.
        Activity existing = activities
                .findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(userId,
                        start.minus(SAME_WORKOUT_WINDOW), start.plus(SAME_WORKOUT_WINDOW))
                .stream()
                .filter(candidate -> isSameWorkoutAs(userId, candidate, incoming))
                .min(java.util.Comparator.comparingLong(candidate ->
                        Math.abs(Duration.between(candidate.getStartTime(), start).toSeconds())))
                .orElse(null);
        if (existing == null) {
            return null;
        }

        // Only the selected row needs a legacy primary snapshot. Doing this for every nearby
        // candidate multiplied writes and introduced count-then-insert races on irrelevant rows.
        sources.ensurePrimary(existing);

        enrich(existing, incoming);
        // The old merged_external_id remembered one extra recording and made a third impossible.
        // An observation row keeps the complete normalized input and has no provider-count limit.
        sources.record(userId, existing.getId(), incoming);
        activities.save(existing);

        log.info("Merged an incoming {} workout into activity {} for user {}: same session, one row",
                incoming.source(), existing.getId(), userId);
        return existing.getId();
    }

    /**
     * Whether these are two recordings of one session.
     *
     * <p>Same sport and close enough in time. The sport check is what stops an early run and the
     * weights straight afterwards being collapsed into one, and it is why the window can be as
     * generous as twenty minutes.
     *
     * <p>A record from the same source is never a merge candidate: two Strava activities twenty
     * minutes apart are two activities Strava knows about separately, and their own external ids
     * already keep them apart.
     */
    private boolean isSameWorkoutAs(UUID userId, Activity candidate, NewActivity incoming) {
        if (candidate.getSource() != null
                && candidate.getSource().equalsIgnoreCase(incoming.source())) {
            return false;
        }
        if (sources.existsProvider(userId, candidate.getId(), incoming.source())) {
            return false;
        }
        if (candidate.getSportType() == null
                || !candidate.getSportType().equals(incoming.sportType())) {
            return false;
        }
        // In the predicate rather than left to the query's bounds alone. The tests mock the
        // repository, so a candidate comes back whatever window is asked for, and the rule that
        // actually decides "same workout" was invisible to every one of them.
        if (Math.abs(Duration.between(candidate.getStartTime(), incoming.startTime()).toSeconds())
                > SAME_WORKOUT_WINDOW.toSeconds()) {
            return false;
        }
        // Time and sport find candidates; duration and distance veto contradictions. Missing data
        // never vetoes, because gym sessions commonly have neither distance nor moving time.
        return compatible(candidate.getDurationSeconds(), incoming.durationSeconds(), 300, 0.25)
                && compatible(number(candidate.getDistanceMeters()), incoming.distanceMeters(), 500, 0.15);
    }

    private static boolean compatible(Number left, Number right, double absolute, double relative) {
        if (left == null || right == null || left.doubleValue() <= 0 || right.doubleValue() <= 0) {
            return true;
        }
        double larger = Math.max(left.doubleValue(), right.doubleValue());
        return Math.abs(left.doubleValue() - right.doubleValue()) <= Math.max(absolute, larger * relative);
    }

    private static Double number(java.math.BigDecimal value) {
        return value == null ? null : value.doubleValue();
    }

    /** A row somebody typed from memory, whose figures are our estimate rather than a measurement. */
    private static boolean handWritten(String source) {
        return Activity.SOURCE_MANUAL.equals(source);
    }

    /**
     * Fills in what the surviving row does not know, and upgrades an estimate to a measurement.
     *
     * <p>Nothing already known is overwritten except the calories, and that one exception is the
     * point of the whole merge for a gym session: the in-app row carries our MET estimate from
     * duration and body mass, the provider row carries what a strap measured, and the second is worth
     * more than the first.
     *
     * <p>Package-private for the one other caller: a workout a provider sends <em>again</em>, whose
     * new values fill the gaps the same way ({@code ActivityService.fillGaps}).
     */
    static void enrich(Activity existing, NewActivity incoming) {
        if (existing.getDurationSeconds() == null) {
            existing.setDurationSeconds(incoming.durationSeconds());
        }
        if (existing.getMovingTimeSeconds() == null) {
            existing.setMovingTimeSeconds(incoming.movingTimeSeconds());
        }
        if (existing.getDistanceMeters() == null && incoming.distanceMeters() != null) {
            existing.setDistanceMeters(ActivityService.scale(incoming.distanceMeters(), 1));
        }
        if (existing.getAvgHr() == null && incoming.avgHeartRate() != null) {
            existing.setAvgHr(ActivityService.toShort(incoming.avgHeartRate()));
        }
        if (existing.getMaxHr() == null && incoming.maxHeartRate() != null) {
            existing.setMaxHr(ActivityService.toShort(incoming.maxHeartRate()));
        }
        if (existing.getAvgPaceSecondsPerKm() == null && incoming.avgPaceSecondsPerKm() != null) {
            existing.setAvgPaceSecondsPerKm(ActivityService.scale(incoming.avgPaceSecondsPerKm(), 1));
        }
        if (existing.getAvgPowerWatts() == null && incoming.avgPowerWatts() != null) {
            existing.setAvgPowerWatts(ActivityService.toShort(incoming.avgPowerWatts()));
        }
        if (existing.getMaxPowerWatts() == null && incoming.maxPowerWatts() != null) {
            existing.setMaxPowerWatts(ActivityService.toShort(incoming.maxPowerWatts()));
        }
        if (existing.getAvgCadence() == null && incoming.avgCadence() != null) {
            existing.setAvgCadence(ActivityService.toShort(incoming.avgCadence()));
        }
        if (existing.getElevationGainMeters() == null && incoming.elevationGainMeters() != null) {
            existing.setElevationGainMeters(ActivityService.scale(incoming.elevationGainMeters(), 1));
        }
        if (existing.getTrainingLoad() == null && incoming.trainingLoad() != null) {
            existing.setTrainingLoad(ActivityService.scale(incoming.trainingLoad(), 1));
        }
        // The exception, and the reason it is one: measured beats our own estimate. Which is also
        // why a hand-written row is not allowed to do it - its calories are the same MET estimate
        // the surviving row may already hold, and letting it overwrite a strap's measurement would
        // run the rule backwards.
        // A session finished in the application is an estimate too (S-072: it now merges like every
        // other source), so it never overwrites a watch's measured figure either.
        if (incoming.calories() != null && !handWritten(incoming.source())
                && !Activity.SOURCE_IN_APP.equals(incoming.source())) {
            existing.setCalories(incoming.calories());
        }
    }
}
