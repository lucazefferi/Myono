package app.hybrx.service;

import app.hybrx.dto.HealthWorkoutUpload;
import app.hybrx.dto.HealthWorkoutWindow;
import app.hybrx.dto.NewActivity;
import app.hybrx.event.ActivityImportedEvent;
import app.hybrx.model.Activity;
import app.hybrx.model.SportType;
import java.time.Duration;
import java.util.HashSet;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Maps Apple/Google summaries onto the same provider-neutral contract used by FIT and Strava. */
@Service
public class HealthWorkoutService {
    private final ActivityService activities;
    private final TrainingLoadCalculator trainingLoad;
    private final UserService users;
    private final ApplicationEventPublisher events;

    public HealthWorkoutService(ActivityService activities, TrainingLoadCalculator trainingLoad,
            UserService users, ApplicationEventPublisher events) {
        this.activities = activities;
        this.trainingLoad = trainingLoad;
        this.users = users;
        this.events = events;
    }

    @Transactional
    public int save(UUID userId, HealthWorkoutUpload upload, HealthWorkoutWindow window) {
        var seen = new HashSet<String>();
        Integer profileMaxHr = users.getProfile(userId).effectiveMaxHr();
        for (var workout : upload.workouts()) {
            validate(workout, window, seen);
            NewActivity normalized = normalize(upload.provider(), workout, profileMaxHr);
            UUID activityId = activities.create(userId, normalized, workout.title(),
                    workout.originalAppId(), workout.providerModifiedAt());
            events.publishEvent(new ActivityImportedEvent(userId, activityId));
        }
        return upload.workouts().size();
    }

    @Transactional
    public long delete(UUID userId, String provider) {
        if (!"HEALTHKIT".equals(provider) && !"HEALTH_CONNECT".equals(provider)) {
            throw new IllegalArgumentException("Invalid health workout provider");
        }
        return activities.deleteAllFromSource(userId, provider);
    }

    private void validate(HealthWorkoutUpload.Workout workout, HealthWorkoutWindow window,
            HashSet<String> seen) {
        if (!seen.add(workout.externalId())
                || workout.startTime().isBefore(window.start())
                || workout.endTime().isAfter(window.end())
                || !workout.endTime().isAfter(workout.startTime())) {
            throw new IllegalArgumentException("Invalid health workout window");
        }
        long elapsed = Duration.between(workout.startTime(), workout.endTime()).toSeconds();
        if (elapsed < 1 || elapsed > 604800
                || workout.movingTimeSeconds() != null && workout.movingTimeSeconds() > elapsed
                || workout.averageHeartRate() != null && workout.maxHeartRate() != null
                        && workout.averageHeartRate() > workout.maxHeartRate()
                || workout.averagePowerWatts() != null && workout.maxPowerWatts() != null
                        && workout.averagePowerWatts() > workout.maxPowerWatts()) {
            throw new IllegalArgumentException("Contradictory health workout metrics");
        }
    }

    private NewActivity normalize(String provider, HealthWorkoutUpload.Workout workout,
            Integer profileMaxHr) {
        SportType sport = SportType.normalize(workout.sportType());
        int elapsed = Math.toIntExact(
                Duration.between(workout.startTime(), workout.endTime()).toSeconds());
        int durationForPace = workout.movingTimeSeconds() == null
                ? elapsed : workout.movingTimeSeconds();
        Double pace = workout.distanceMeters() == null ? null
                : durationForPace / (workout.distanceMeters() / 1000d);
        Integer cadence = workout.averageCadenceSpm() == null ? null
                : (int) Math.round((sport == SportType.RUNNING || sport == SportType.WALKING
                        || sport == SportType.HIKING)
                        ? workout.averageCadenceSpm() / 2d : workout.averageCadenceSpm());
        Integer maxHr = profileMaxHr;
        if (maxHr == null || workout.maxHeartRate() != null && workout.maxHeartRate() > maxHr) {
            maxHr = workout.maxHeartRate();
        }
        int loadDuration = workout.movingTimeSeconds() == null
                ? elapsed : workout.movingTimeSeconds();
        Double load = trainingLoad.calculate(
                loadDuration, workout.averageHeartRate(), maxHr, null);
        return new NewActivity(workout.startTime(), sport.id(), elapsed,
                workout.movingTimeSeconds(), workout.distanceMeters(), workout.averageHeartRate(),
                workout.maxHeartRate(), pace, workout.averagePowerWatts(), workout.maxPowerWatts(),
                cadence, workout.elevationGainMeters(), workout.calories(), load,
                workout.externalId(), provider, null);
    }
}
