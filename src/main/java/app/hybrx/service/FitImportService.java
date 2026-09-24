package app.hybrx.service;



import app.hybrx.dto.AthleteProfile;
import app.hybrx.dto.NewActivity;
import app.hybrx.dto.ParsedActivity;
import app.hybrx.dto.ParsedSample;
import app.hybrx.event.ActivityImportedEvent;
import app.hybrx.exception.FitParsingException;
import app.hybrx.model.Activity;
import app.hybrx.model.ImportJob;
import app.hybrx.repository.TelemetryBatchWriter;
import app.hybrx.service.fit.FitParser;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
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

    /**
     * At most this many samples of one activity are stored.
     *
     * <p>Every sample of every file used to be written, bounded only by what the parser can hold in
     * the heap: a valid 2.86 MiB file with half a million readings became half a million rows, and
     * one upload of twenty such files filled the database volume - PostgreSQL stops writing, the
     * application stops for everybody (scan S-088). Three times the points a chart draws
     * ({@link TelemetryQueryService#MAX_POINTS}), which is also every second of an hour: a longer
     * session keeps a reading every few seconds, and the heart-rate zones count the seconds between
     * readings rather than the readings, so they stay right.
     */
    static final int MOST_SAMPLES_KEPT = 3_600;

    /** How far outside its own session a reading may sit and still be the session's. */
    private static final Duration SESSION_MARGIN = Duration.ofMinutes(1);

    private final FitParser parser;
    private final FitFileStorage storage;
    private final ActivityService activities;
    private final TelemetryBatchWriter telemetryWriter;
    private final TrainingLoadCalculator trainingLoad;
    private final UserService users;
    private final ImportMetrics metrics;
    private final ApplicationEventPublisher events;

    public FitImportService(
            FitParser parser,
            FitFileStorage storage,
            ActivityService activities,
            TelemetryBatchWriter telemetryWriter,
            TrainingLoadCalculator trainingLoad,
            UserService users,
            ImportMetrics metrics,
            ApplicationEventPublisher events) {
        this.parser = parser;
        this.storage = storage;
        this.activities = activities;
        this.telemetryWriter = telemetryWriter;
        this.trainingLoad = trainingLoad;
        this.users = users;
        this.metrics = metrics;
        this.events = events;
    }

    /**
     * Parses the job's file and stores the resulting workout.
     *
     * <p>The samples go to whatever workout comes back: a new one, or the one a Strava or phone
     * recording of the same session already made, which gets its charts this way. <b>Not to one this
     * very file already made.</b> The job's state is written after the import commits, in a
     * transaction of its own; if that write fails the job is retried, the file is read again, the
     * workout is recognised by its hash - and the samples used to be written a second time over the
     * first, every second twice in the charts and in the time per zone (found on 24/09, bringing
     * power and cadence onto the charts).
     *
     * @param job a job already marked {@code RUNNING} by the poller
     * @return the id of the created activity
     * @throws FitParsingException when the file cannot be decoded; the caller decides whether to
     *     retry or give up
     */
    @Transactional
    public UUID importJob(ImportJob job) {
        Path file = storage.resolve(job.getStoredPath());
        ParsedActivity parsed = parser.parse(file);

        var result = activities.createWithResult(job.getUserId(), toNewActivity(job, parsed), null);
        UUID activityId = result.activityId();
        if (result.disposition() == ActivityService.WriteDisposition.REPLAYED) {
            log.info("Activity {} was already imported from this file for user {}: samples kept as they are",
                    activityId, job.getUserId());
            return activityId;
        }
        int written = telemetryWriter.write(activityId, job.getUserId(), samplesToKeep(parsed));
        metrics.recordSamplesInserted(written);

        log.info("Imported activity {} with {} samples for user {}", activityId, written, job.getUserId());

        // Published after the writes so listeners never observe a half-built activity. Cache
        // eviction and any AI follow-up happen through this, not through direct calls.
        events.publishEvent(new ActivityImportedEvent(job.getUserId(), activityId));
        return activityId;
    }

    /**
     * The readings an activity keeps: those inside its own session, at most
     * {@link #MOST_SAMPLES_KEPT}, thinned evenly - the first and the last always kept.
     *
     * <p>Inside the session because the file says where the session is, and a reading dated years
     * away from it is not the session's: it is either a broken clock or somebody filling the disk.
     * A file without a start or a duration keeps its readings as they are, thinned all the same.
     */
    static List<ParsedSample> samplesToKeep(ParsedActivity parsed) {
        List<ParsedSample> samples = parsed.samples();
        if (parsed.startTime() != null && parsed.durationSeconds() != null) {
            Instant from = parsed.startTime().minus(SESSION_MARGIN);
            Instant to = parsed.startTime().plusSeconds(parsed.durationSeconds()).plus(SESSION_MARGIN);
            samples = samples.stream()
                    .filter(sample -> !sample.time().isBefore(from) && !sample.time().isAfter(to))
                    .toList();
        }
        if (samples.size() <= MOST_SAMPLES_KEPT) {
            return samples;
        }
        // Every step-th reading up to the last, which is kept apart: at most MOST_SAMPLES_KEPT.
        int step = Math.ceilDiv(samples.size() - 1, MOST_SAMPLES_KEPT - 1);
        List<ParsedSample> kept = new ArrayList<>(MOST_SAMPLES_KEPT);
        for (int i = 0; i < samples.size() - 1; i += step) {
            kept.add(samples.get(i));
        }
        kept.add(samples.get(samples.size() - 1));
        return kept;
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
