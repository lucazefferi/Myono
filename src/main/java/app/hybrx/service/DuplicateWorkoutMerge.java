package app.hybrx.service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import app.hybrx.dto.NewActivity;
import app.hybrx.model.Activity;
import app.hybrx.repository.ActivityRepository;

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
 * <p><b>A hand-written record has no clock.</b> That is the second rule here and it was learned the
 * same way as the first: <i>"ho fatto sei sedute questa settimana, non tre"</i> — a run done in the
 * evening and typed into "inserisci attività manualmente" at 21:29 was stamped 21:29, because that
 * is when it was typed. The provider's recording of the same run said 18:30. Three hours apart, so
 * the twenty-minute window could not see them as one workout however carefully it was applied, and
 * the athlete's week counted the run twice.
 *
 * <p>So a hand-written row is matched on the <b>athlete's local day</b> instead of the minute, which
 * is the only claim it actually makes: somebody writing down a run is saying "I ran today", not "I
 * started at 21:29". Two guards keep that from over-merging. A row may absorb <b>one</b> other
 * recording and no more, so two real sessions in a day cannot collapse into one. And where both
 * sides state a distance they have to agree within {@link #DISTANCE_TOLERANCE}: a typed "5 km" and a
 * recorded 8,5 km are two different runs, whatever day they share.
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

    /**
     * How far two distances may differ and still be the same run.
     *
     * <p>A quarter. The form asks for kilometres and hundreds of metres, so what an athlete types is
     * a rounded memory — 5,3 km is written down as "5 km" and that must still match. What this
     * refuses is the other case: the athlete ran twice today, wrote down the short one, and the long
     * one arrives from the watch. Same sport, same day, and not the same workout.
     *
     * <p>Only applied when both sides have a distance. A gym session has none, and refusing to merge
     * for want of a number neither record carries would put the duplicate back.
     */
    private static final double DISTANCE_TOLERANCE = 0.25;

    private final ActivityRepository activities;
    private final AthleteClock clock;

    public DuplicateWorkoutMerge(ActivityRepository activities, AthleteClock clock) {
        this.activities = activities;
        this.clock = clock;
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
        // The athlete's whole local day, not twenty minutes either side. A hand-written record is
        // stamped when it was typed, so the row that means the same workout can be hours away in
        // either direction; reading the day costs the same single query and lets the rules below
        // decide, which is where the judgement belongs. Widened to contain the twenty-minute window
        // too, so a workout started just before midnight still finds its other half.
        ZoneId zone = clock.zoneOf(userId);
        LocalDate day = start.atZone(zone).toLocalDate();
        Instant from = min(day.atStartOfDay(zone).toInstant(), start.minus(SAME_WORKOUT_WINDOW));
        Instant to = max(day.plusDays(1).atStartOfDay(zone).toInstant(), start.plus(SAME_WORKOUT_WINDOW));

        Activity existing = activities
                .findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(userId, from, to)
                .stream()
                .filter(candidate -> isSameWorkoutAs(candidate, incoming, zone))
                .min(java.util.Comparator.comparingLong(candidate ->
                        Math.abs(Duration.between(candidate.getStartTime(), start).toSeconds())))
                .orElse(null);
        if (existing == null) {
            return null;
        }

        enrich(existing, incoming);
        // Remembered so the next sync recognises this workout as already imported. Without it the
        // provider's id belongs to nothing - the surviving row's own external_id is the other
        // source's - and the duplicate this class exists to prevent comes straight back.
        existing.setMergedExternalId(incoming.externalId());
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
    private static boolean isSameWorkoutAs(Activity candidate, NewActivity incoming, ZoneId zone) {
        if (candidate.getSource() != null && candidate.getSource().equals(incoming.source())) {
            return false;
        }
        // One row accounts for one other recording. Without this a single hand-written run would go
        // on absorbing every workout of that sport for the rest of the day: an athlete who ran twice
        // and wrote one of them down would end the day with one activity where they had done two,
        // which is this bug inverted and harder to notice.
        if (candidate.getMergedExternalId() != null) {
            return false;
        }
        if (candidate.getSportType() == null
                || !candidate.getSportType().equals(incoming.sportType())) {
            return false;
        }

        long apart = Math.abs(Duration.between(
                candidate.getStartTime(), incoming.startTime()).toSeconds());
        if (apart <= SAME_WORKOUT_WINDOW.toSeconds()) {
            return true;
        }
        // Beyond the window only a hand-written record qualifies, and only for the day it claims.
        // Anything else keeps a real clock: two provider recordings three hours apart on one day are
        // two workouts, and merging them would delete training the athlete actually did.
        return handWritten(candidate.getSource()) != handWritten(incoming.source())
                && sameDay(candidate.getStartTime(), incoming.startTime(), zone)
                && distancesAgree(candidate.getDistanceMeters(), incoming.distanceMeters());
    }

    /** A row somebody typed from memory, whose start time is when they typed it. */
    private static boolean handWritten(String source) {
        return Activity.SOURCE_MANUAL.equals(source);
    }

    private static boolean sameDay(Instant one, Instant other, ZoneId zone) {
        return one != null && other != null
                && one.atZone(zone).toLocalDate().equals(other.atZone(zone).toLocalDate());
    }

    /**
     * Whether two distances are close enough to be one run, or either side does not state one.
     *
     * <p>A missing distance is not a mismatch: a gym session has none, and demanding agreement on a
     * number neither row carries would refuse every merge this class exists to make.
     */
    private static boolean distancesAgree(java.math.BigDecimal known, Double incoming) {
        if (known == null || incoming == null || known.signum() <= 0 || incoming <= 0) {
            return true;
        }
        double mine = known.doubleValue();
        return Math.abs(mine - incoming) / Math.max(mine, incoming) <= DISTANCE_TOLERANCE;
    }

    private static Instant min(Instant one, Instant other) {
        return one.isBefore(other) ? one : other;
    }

    private static Instant max(Instant one, Instant other) {
        return one.isAfter(other) ? one : other;
    }

    /**
     * Fills in what the surviving row does not know, and upgrades an estimate to a measurement.
     *
     * <p>Nothing already known is overwritten except the calories, and that one exception is the
     * point of the whole merge for a gym session: the in-app row carries our MET estimate from
     * duration and body mass, the provider row carries what a strap measured, and the second is worth
     * more than the first.
     */
    private static void enrich(Activity existing, NewActivity incoming) {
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
        if (incoming.calories() != null && !handWritten(incoming.source())) {
            existing.setCalories(incoming.calories());
        }
    }
}
