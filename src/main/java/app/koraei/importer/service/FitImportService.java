package app.koraei.importer.service;

import app.koraei.activity.dto.NewActivity;
import app.koraei.activity.model.Activity;
import app.koraei.activity.service.ActivityService;
import app.koraei.analytics.service.TrainingLoadCalculator;
import app.koraei.importer.event.ActivityImportedEvent;
import app.koraei.importer.fit.FitParser;
import app.koraei.importer.fit.FitParsingException;
import app.koraei.importer.fit.ParsedActivity;
import app.koraei.importer.model.ImportJob;
import app.koraei.importer.repository.TelemetryBatchWriter;
import app.koraei.user.dto.AthleteProfile;
import app.koraei.user.service.UserService;

import java.nio.file.Path;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;


/**
 * Turns one queued file into a stored workout.
 *
 * <p>Everything a single file produces — the activity row, its telemetry, the job's final state —
 * commits in one transaction (spec §8.2). That is what guarantees an athlete never sees a workout
 * with half its samples: either the whole import lands, or none of it does and the job is retried.
 *
 * <p>Runs on a worker thread, never inside an HTTP request.
 */
@Service
public class FitImportService {

    private static final Logger log = LoggerFactory.getLogger(FitImportService.class);

    private final FitParser parser;
    private final FitFileStorage storage;
    private final ActivityService activities;
    private final TelemetryBatchWriter telemetryWriter;
    private final TrainingLoadCalculator trainingLoad;
    private final UserService users;
    private final ApplicationEventPublisher events;

    public FitImportService(
            FitParser parser,
            FitFileStorage storage,
            ActivityService activities,
            TelemetryBatchWriter telemetryWriter,
            TrainingLoadCalculator trainingLoad,
            UserService users,
            ApplicationEventPublisher events) {
        this.parser = parser;
        this.storage = storage;
        this.activities = activities;
        this.telemetryWriter = telemetryWriter;
        this.trainingLoad = trainingLoad;
        this.users = users;
        this.events = events;
    }

    /**
     * Parses the job's file and stores the resulting workout.
     *
     * @param job a job already marked {@code RUNNING} by the poller
     * @return the id of the created activity
     * @throws app.koraei.importer.fit.FitParsingException when the file cannot be decoded; the
     *     caller decides whether to retry or give up
     */
    @Transactional
    public UUID importJob(ImportJob job) {
        Path file = storage.resolve(job.getStoredPath());
        ParsedActivity parsed = parser.parse(file);

        UUID activityId = activities.create(job.getUserId(), toNewActivity(job, parsed));
        int written = telemetryWriter.write(activityId, job.getUserId(), parsed.samples());

        log.info("Imported activity {} with {} samples for user {}", activityId, written, job.getUserId());

        // Published after the writes so listeners never observe a half-built activity. Cache
        // eviction and any AI follow-up happen through this, not through direct calls.
        events.publishEvent(new ActivityImportedEvent(job.getUserId(), activityId));
        return activityId;
    }

    private NewActivity toNewActivity(ImportJob job, ParsedActivity parsed) {
        return new NewActivity(
                parsed.startTime(),
                parsed.sportType(),
                parsed.durationSeconds(),
                parsed.movingSeconds(),
                parsed.distanceMeters(),
                parsed.avgHeartRate(),
                parsed.maxHeartRate(),
                parsed.avgPaceSecondsPerKm(),
                parsed.avgPowerWatts(),
                parsed.maxPowerWatts(),
                parsed.avgCadence(),
                parsed.elevationGainM(),
                parsed.calories(),
                computeTrainingLoad(job.getUserId(), parsed),
                // The content hash doubles as the dedup key, so the unique constraint on
                // (user_id, source, external_id) also catches a re-import that slipped past the
                // job-level check.
                job.getFileSha256(),
                Activity.SOURCE_FIT_UPLOAD,
                job.getStoredPath());
    }

    /**
     * TRIMP needs the athlete's maximum heart rate, which lives on their profile — declared, or
     * estimated from their date of birth. With neither, the session simply has no load value
     * rather than a made-up one.
     */
    private Double computeTrainingLoad(UUID userId, ParsedActivity parsed) {
        AthleteProfile profile = users.getProfile(userId);
        Integer maxHeartRate = profile.effectiveMaxHr();
        Integer sessionMax = parsed.maxHeartRate();

        // If the session peaked above the assumed maximum, trust the measurement over the estimate.
        if (maxHeartRate == null || (sessionMax != null && sessionMax > maxHeartRate)) {
            maxHeartRate = sessionMax;
        }

        Integer duration = parsed.movingSeconds() != null ? parsed.movingSeconds() : parsed.durationSeconds();
        return trainingLoad.calculate(duration, parsed.avgHeartRate(), maxHeartRate, null);
    }
}
