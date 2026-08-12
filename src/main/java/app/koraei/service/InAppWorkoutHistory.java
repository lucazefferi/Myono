package app.koraei.service;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.koraei.event.ActivityImportedEvent;
import app.koraei.event.ActivityRemovedEvent;
import app.koraei.model.Activity;
import app.koraei.model.SportType;
import app.koraei.model.WorkoutSession;
import app.koraei.repository.ActivityRepository;
import app.koraei.util.IdGenerator;

/**
 * Puts a workout performed in the application into the same history as one that arrived from a
 * watch.
 *
 * <p>The two used to be separate. Workouts tracked in the app lived in {@code workout_sessions} and
 * imports lived in {@code activities}, and every figure on the dashboard — the recent list, the
 * weekly volume, the four load tiles, the calories — read the second table only. So pressing
 * "Termina Allenamento" appeared to lose the workout: it was stored, and the athlete had no way of
 * seeing it anywhere they looked.
 *
 * <p>Finishing a session now also writes a companion row in {@code activities}. Everything built on
 * that table then includes the workout with no further change, which is the point: one history, not
 * two lists that have to be merged correctly in every place that reads them.
 *
 * <p>The companion row is written idempotently. Its source is {@code IN_APP} and its external id is
 * the session's id, so the unique index on {@code (user_id, source, external_id)} is what guarantees
 * a finish that is retried, double-submitted, or replayed cannot produce two workouts. The check
 * before the insert is a courtesy to the log; the index is the guarantee.
 *
 * <p>Deleting the session takes the companion with it. A history the athlete has cleaned up must
 * stay cleaned up, and a row that outlived its session would be unreachable — there would be no
 * workout behind the link.
 */
@Service
public class InAppWorkoutHistory {

    private static final Logger log = LoggerFactory.getLogger(InAppWorkoutHistory.class);

    private final ActivityRepository activities;
    private final UserService users;
    private final WorkoutEnergyEstimate energy;
    private final IdGenerator ids;
    private final ApplicationEventPublisher events;

    public InAppWorkoutHistory(ActivityRepository activities, UserService users,
            WorkoutEnergyEstimate energy, IdGenerator ids, ApplicationEventPublisher events) {
        this.activities = activities;
        this.users = users;
        this.energy = energy;
        this.ids = ids;
        this.events = events;
    }

    /**
     * Records a finished session in the activity history.
     *
     * <p>Called from inside the transaction that finishes the session, so the workout and its
     * history row commit together or not at all.
     *
     * @param session a session that has just been finished; unfinished ones are ignored, because a
     *                workout still in progress has no duration to record
     */
    @Transactional
    public void record(UUID userId, WorkoutSession session) {
        if (session.getFinishedAt() == null) {
            return;
        }
        String externalId = session.getId().toString();
        if (activities.existsByUserIdAndSourceAndExternalId(userId, Activity.SOURCE_IN_APP, externalId)) {
            return;
        }

        Activity activity = new Activity(
                ids.newId(), userId, session.getStartedAt(), SportType.STRENGTH.id());
        activity.setSource(Activity.SOURCE_IN_APP);
        activity.setExternalId(externalId);
        activity.setTitle(session.getPlanName());

        int durationSeconds = (int) Duration.between(
                session.getStartedAt(), session.getFinishedAt()).toSeconds();
        if (durationSeconds > 0) {
            activity.setDurationSeconds(durationSeconds);
            activity.setCalories(energy.estimateKcal(durationSeconds, bodyMassOf(userId)));
        }

        // No training load. TRIMP needs a heart rate, this workout has none, and
        // TrainingLoadCalculator is explicit that a session without one has no load that can be
        // honestly reported. A number invented here would land in the acute:chronic ratio, which is
        // the one figure on the dashboard an athlete is meant to act on.

        activities.save(activity);
        // The same event the FIT and Strava importers publish. Without it, finishing a workout in
        // the application updated the history and told nothing else - not the cached dashboard
        // figures, and not the coach's advice about the last session, which would have gone on
        // discussing the workout before this one.
        events.publishEvent(new ActivityImportedEvent(userId, activity.getId()));
        log.info("Recorded in-app workout {} in the activity history for user {}",
                session.getId(), userId);
    }

    /**
     * Moves the companion row when the session behind it is moved.
     *
     * <p>Without this, correcting a Friday session logged on Sunday would fix the gym history and
     * leave the activity history saying Sunday - the same training on two screens with two dates,
     * which is worse than the original mistake because it looks like two workouts.
     *
     * <p>Silent when there is no companion. An unfinished session has none yet: it gets one when it
     * ends, built from the corrected times, so nothing is lost by there being nothing to move.
     */
    @Transactional
    public void moveTo(UUID userId, WorkoutSession session) {
        activities.findByUserIdAndSourceAndExternalId(
                        userId, Activity.SOURCE_IN_APP, session.getId().toString())
                .ifPresent(activity -> {
                    activity.setStartTime(session.getStartedAt());
                    activities.save(activity);
                    // The same event an import publishes. The cached dashboard figures and the
                    // coach's advice are both built from when training happened, so moving one
                    // without saying so leaves the page showing the week it used to be in.
                    events.publishEvent(new ActivityImportedEvent(userId, activity.getId()));
                    log.info("Moved the activity for in-app workout {} to {}",
                            session.getId(), session.getStartedAt());
                });
    }

    /**
     * Removes the companion row when the session behind it is deleted.
     *
     * <p>And says so. Reported from production: an athlete logged a gym workout, watched the week go to
     * 2 / 2, deleted it, and the tile still read 2 / 2. The row was gone from the database the whole
     * time — what was left was the cached dashboard summary, which nothing had told. Recording a workout
     * announced itself, moving one announced itself, and removing one did not, so the two halves of the
     * same story disagreed for the fifteen minutes the cache lives.
     *
     * <p>A removal event rather than the import one: {@code PlannedSessionService} listens for imports to
     * tick off a session planned for that day, and telling it a deletion is an import would mark a plan
     * done because a workout was deleted.
     *
     * <p>Announced only when a row actually went. Deleting a session that never finished has no
     * companion to remove, and an event for nothing would evict a cache that was still correct.
     */
    @Transactional
    public void forget(UUID userId, UUID sessionId) {
        activities.findByUserIdAndSourceAndExternalId(
                        userId, Activity.SOURCE_IN_APP, sessionId.toString())
                .ifPresent(activity -> {
                    activities.deleteByUserIdAndSourceAndExternalId(
                            userId, Activity.SOURCE_IN_APP, sessionId.toString());
                    events.publishEvent(new ActivityRemovedEvent(userId, activity.getId()));
                    log.info("Removed the activity for in-app workout {} of user {}", sessionId, userId);
                });
    }

    private BigDecimal bodyMassOf(UUID userId) {
        try {
            return users.getProfile(userId).weightKg();
        } catch (RuntimeException e) {
            // A missing profile is not a reason to lose the workout. Without a weight there is no
            // calorie estimate, which is the honest outcome anyway.
            return null;
        }
    }
}
