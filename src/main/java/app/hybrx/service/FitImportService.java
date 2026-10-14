package app.hybrx.service;



import app.hybrx.dto.AthleteProfile;
import app.hybrx.dto.NewActivity;
import app.hybrx.dto.ParsedActivity;
import app.hybrx.event.ActivityImportedEvent;
import app.hybrx.exception.FitParsingException;
import app.hybrx.model.Activity;
import app.hybrx.model.ImportJob;
import app.hybrx.repository.ActivityLapRepository;
import app.hybrx.repository.ImportJobRepository;
import app.hybrx.service.fit.FitParser;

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
    private final TelemetryIntake intake;
    private final TrainingLoadCalculator trainingLoad;
    private final UserService users;
    private final ImportMetrics metrics;
    private final ApplicationEventPublisher events;
    private final ActivityLapRepository laps;
    private final ImportJobRepository jobs;

    public FitImportService(
            FitParser parser,
            FitFileStorage storage,
            ActivityService activities,
            TelemetryIntake intake,
            TrainingLoadCalculator trainingLoad,
            UserService users,
            ImportMetrics metrics,
            ApplicationEventPublisher events,
            ActivityLapRepository laps,
            ImportJobRepository jobs) {
        this.parser = parser;
        this.storage = storage;
        this.activities = activities;
        this.intake = intake;
        this.trainingLoad = trainingLoad;
        this.users = users;
        this.metrics = metrics;
        this.events = events;
        this.laps = laps;
        this.jobs = jobs;
    }

    /**
     * Parses the job's file and stores the resulting workout.
     *
     * <p>The samples go to whatever workout comes back: a new one, or the one a Strava or phone
     * recording of the same session already made, which gets its charts this way - unless it has a
     * series already, Strava's for one: the first series wins ({@link TelemetryIntake}). <b>Not to one
     * this very file already made.</b> The job's state is written after the import commits, in a
     * transaction of its own; if that write fails the job is retried, the file is read again, the
     * workout is recognised by its hash - and the samples used to be written a second time over the
     * first, every second twice in the charts and in the time per zone (found on 24/09, bringing
     * power and cadence onto the charts).
     *
     * <p><b>The job's row is held first</b> ({@link ImportJobRepository#holdForImport}, taglio 9, D9): a
     * «Ricomincia da zero» arriving half way waits for this import and takes its workout with the rest,
     * and a job the reset has already cleared imports nothing - the athlete has just read «i tuoi dati
     * sono stati azzerati».
     *
     * @param job a job already marked {@code RUNNING} by the poller
     * @return the id of the created activity, or null when the job is no longer there
     * @throws FitParsingException when the file cannot be decoded; the caller decides whether to
     *     retry or give up
     */
    @Transactional
    public UUID importJob(ImportJob job) {
        if (jobs.holdForImport(job.getId(), job.getUserId()) == 0) {
            log.info("Job {} is gone (a reset cleared it): nothing imported", job.getId());
            return null;
        }
        Path file = storage.resolve(job.getStoredPath());
        ParsedActivity parsed = parser.parse(file);

        // Un file dal «+» di un allenamento si unisce a lui (V162, 13/10); da /import, come sempre.
        var result = job.getOntoActivityId() != null
                ? activities.createOntoWithResult(job.getUserId(), toNewActivity(job, parsed), job.getOntoActivityId())
                : activities.createWithResult(job.getUserId(), toNewActivity(job, parsed), null);
        UUID activityId = result.activityId();
        if (result.disposition() == ActivityService.WriteDisposition.REPLAYED) {
            log.info("Activity {} was already imported from this file for user {}: samples kept as they are",
                    activityId, job.getUserId());
            return activityId;
        }
        // Through the one door every series comes in by (TelemetryIntake): the same window and cap as
        // any other source, and nothing written over the series Strava or the phone already brought.
        int written = intake.accept(job.getUserId(), activityId, parsed.startTime(),
                parsed.durationSeconds(), parsed.samples()).written();
        metrics.recordSamplesInserted(written);
        // And its laps, the watch's own table («Hybrx non mostra i lap», 25/09). The first source
        // wins here too: a workout that came from Strava with its laps keeps them.
        laps.writeIfNone(job.getUserId(), activityId, Activity.SOURCE_FIT_UPLOAD, parsed.laps());
        // E la dinamica di corsa della sessione (14/10): l'orologio la scrive sopra a quella di uno screenshot.
        activities.recordRunningForm(job.getUserId(), activityId, parsed.runningForm());

        log.info("Imported activity {} with {} samples for user {}", activityId, written, job.getUserId());

        // Published after the writes so listeners never observe a half-built activity. Cache
        // eviction and any AI follow-up happen through this, not through direct calls.
        events.publishEvent(new ActivityImportedEvent(job.getUserId(), activityId));
        return activityId;
    }

    /**
     * Throws the uploaded file away, once its job has reached its end.
     *
     * <p>The file is read once and not kept: the workout and its samples are in the database, and
     * nothing reads an original after the import. Decided on 23/09 - <i>«una volta che l'abbiamo
     * letto perché non scartare?»</i> - for the same reason photographs are read and thrown away:
     * a {@code .FIT} carries the GPS track, and a copy nobody needs is a copy that can leak. Called by
     * the poller only on a final state, never before a retry, which still needs the file. A file that
     * cannot be deleted is logged and left: the import already happened, and the account deletion
     * removes whatever is left.
     */
    public void forgetTheFile(ImportJob job) {
        try {
            storage.delete(job.getStoredPath());
        } catch (RuntimeException e) {
            log.warn("Could not delete the uploaded file of job {}: {}", job.getId(),
                    e.getClass().getSimpleName());
        }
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
                Activity.SOURCE_FIT_UPLOAD);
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
