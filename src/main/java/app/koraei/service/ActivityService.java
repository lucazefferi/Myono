package app.koraei.service;



import app.koraei.dto.NewActivity;
import app.koraei.exception.NotFoundException;
import app.koraei.event.ActivityRemovedEvent;
import app.koraei.model.Activity;
import app.koraei.repository.ActivityRepository;
import app.koraei.util.IdGenerator;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;


/**
 * Owns the {@code activities} table: everything that creates, reads or deletes a workout goes
 * through here (spec §4.3).
 *
 * <p>Other modules — the importer today, the AI coach tomorrow — call these methods instead of
 * reaching for the repository, so the tenant filter and the numeric conversions live in one place.
 */
@Service
public class ActivityService {

    private static final Logger log = LoggerFactory.getLogger(ActivityService.class);

    private final ActivityRepository activities;
    private final IdGenerator idGenerator;
    private final DuplicateWorkoutMerge merge;
    private final ApplicationEventPublisher events;

    public ActivityService(ActivityRepository activities, IdGenerator idGenerator,
            DuplicateWorkoutMerge merge, ApplicationEventPublisher events) {
        this.activities = activities;
        this.idGenerator = idGenerator;
        this.merge = merge;
        this.events = events;
    }

    /**
     * Persists a workout decoded from an uploaded file.
     *
     * @param userId the owner, always resolved server-side by the caller
     * @return the id of the new activity, which the caller needs to attach telemetry to it
     */
    @Transactional
    public UUID create(UUID userId, NewActivity source) {
        // The same workout can reach us twice: finished in the application, then synced from a
        // provider that also recorded it. Merging here rather than filtering on every read is what
        // keeps the week's totals honest without touching fourteen queries - see DuplicateWorkoutMerge.
        UUID merged = merge.mergeInto(userId, source);
        if (merged != null) {
            // The importer attaches telemetry to whatever id comes back, so it lands on the surviving
            // activity and the merged workout keeps its detail.
            return merged;
        }

        Activity activity = new Activity(
                idGenerator.newId(), userId, source.startTime(), source.sportType());

        activity.setSource(source.source());
        activity.setExternalId(source.externalId());
        activity.setDurationSeconds(source.durationSeconds());
        activity.setMovingTimeSeconds(source.movingTimeSeconds());
        activity.setDistanceMeters(scale(source.distanceMeters(), 1));
        activity.setAvgHr(toShort(source.avgHeartRate()));
        activity.setMaxHr(toShort(source.maxHeartRate()));
        activity.setAvgPaceSecondsPerKm(scale(source.avgPaceSecondsPerKm(), 1));
        activity.setAvgPowerWatts(toShort(source.avgPowerWatts()));
        activity.setMaxPowerWatts(toShort(source.maxPowerWatts()));
        activity.setAvgCadence(toShort(source.avgCadence()));
        activity.setElevationGainMeters(scale(source.elevationGainMeters(), 1));
        activity.setCalories(source.calories());
        activity.setTrainingLoad(scale(source.trainingLoad(), 1));
        activity.setFitFilePath(source.storedFilePath());

        // saveAndFlush, not save: the importer writes this activity's telemetry immediately
        // afterwards with plain JDBC, in the same transaction. JPA would normally defer the
        // INSERT until the transaction commits, so the telemetry rows would hit a foreign key
        // pointing at an activity the database cannot see yet.
        activities.saveAndFlush(activity);
        log.debug("Stored activity {} for user {}", activity.getId(), userId);
        return activity.getId();
    }

    /**
     * @throws NotFoundException when no such activity exists <em>or</em> it belongs to someone else
     *     — the caller cannot tell the two apart, which is the point (spec §7.6)
     */
    @Transactional(readOnly = true)
    public Activity requireOwned(UUID activityId, UUID userId) {
        return activities.findByIdAndUserId(activityId, userId)
                .orElseThrow(() -> new NotFoundException("No activity " + activityId + " for this user"));
    }

    /**
     * Deletes a workout and, through the schema's cascade, its telemetry.
     *
     * <p>And announces it, so everything built on this history hears: the cached dashboard figures, and
     * any planned session this workout had ticked off. The controller used to clear the cache itself
     * afterwards, which worked here and worked nowhere else - the gym-session delete had no such line
     * and shipped a week that went on counting a workout the athlete had removed. Announcing it from
     * the one place that does the deleting is what makes that impossible rather than remembered.
     *
     * @throws NotFoundException when the activity is missing or not the caller's
     */
    @Transactional
    public void delete(UUID activityId, UUID userId) {
        requireOwned(activityId, userId);
        activities.deleteByIdAndUserId(activityId, userId);
        events.publishEvent(new ActivityRemovedEvent(userId, activityId));
        log.info("Deleted activity {} for user {}", activityId, userId);
    }

    /**
     * Deletes every workout this athlete imported from one source, and their telemetry with them.
     *
     * <p>This exists for severing a provider connection. It is deliberately blunt and deliberately
     * loud in the log: it is the one operation in the application that destroys an athlete's
     * history without them naming a single workout, so whoever calls it must have asked first.
     *
     * @return how many workouts were removed
     */
    @Transactional
    public long deleteAllFromSource(UUID userId, String source) {
        long removed = activities.deleteByUserIdAndSource(userId, source);
        log.info("Deleted {} {} activities for user {}", removed, source, userId);
        return removed;
    }

    /**
     * Deletes one imported workout, named the way its source names it.
     *
     * <p>For provider deletions: the notification carries the provider's id, not ours.
     *
     * @return whether anything was removed; false simply means we never had it
     */
    @Transactional
    public boolean deleteFromSource(UUID userId, String source, String externalId) {
        boolean removed = activities.deleteByUserIdAndSourceAndExternalId(userId, source, externalId) > 0;
        if (removed) {
            log.info("Deleted {} activity {} for user {}", source, externalId, userId);
        }
        return removed;
    }

    /** Guards against a value too large for the column, which would fail the insert. */
    /**
     * Loose provider numbers into the columns' own types.
     *
     * <p>Package-private and static because there are two writers now: this one, and
     * {@link DuplicateWorkoutMerge} when a second recording of the same workout is folded into a row
     * already on file. A second copy of the rounding would be two definitions of what a stored
     * distance is, and they would agree until the day one of them was tuned.
     */
    static BigDecimal scale(Double value, int decimals) {
        return value == null ? null : BigDecimal.valueOf(value).setScale(decimals, RoundingMode.HALF_UP);
    }

    static Short toShort(Integer value) {
        if (value == null) {
            return null;
        }
        // Devices occasionally emit implausible spikes; clamping keeps a glitch from failing the
        // whole import over a single bad reading.
        int clamped = Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, value));
        return (short) clamped;
    }
}
