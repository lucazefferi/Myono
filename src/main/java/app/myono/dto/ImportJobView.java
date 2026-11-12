package app.myono.dto;

import app.myono.model.ImportJob;

import java.time.Instant;
import java.util.UUID;

/**
 * What the import page is told about a job.
 *
 * <p>A view model rather than the entity, so templates cannot reach internals such as the stored
 * file path or the content hash (spec §4.4).
 *
 * @param status       current state, whose lower case names the row's state class
 *                     ({@code job-state-running}) and its message key, unless the job has an
 *                     activity: that row says «Vedi attività», with {@code job-state-open}
 * @param errorMessage what the job recorded when it failed: a message key (see {@link #errorKey()})
 * @param activityId   the workout created, once the job succeeds
 * @param createdAt    when the file was uploaded: the row's «Caricato»
 * @param workoutAt    when the workout in the file started, or null while the job has no activity
 *                     (queued, running, failed, or its workout deleted): the row's «Allenamento».
 *                     Uploading a year of history in batches gives twenty rows the same upload day,
 *                     and the day of the run is what tells them apart (04/10)
 * @param active       still pending or running: the fragment keeps polling while any job is
 */
public record ImportJobView(
        String filename,
        String status,
        String errorMessage,
        UUID activityId,
        Instant createdAt,
        Instant workoutAt,
        boolean active) {

    /**
     * @param workoutAt the start of the job's activity, read by the caller for the whole list at once
     *                  ({@code ImportJobService.recentFor}); null when there is none
     */
    public static ImportJobView from(ImportJob job, Instant workoutAt) {
        return new ImportJobView(
                job.getOriginalFilename(),
                job.getStatus().name(),
                job.getErrorMessage(),
                job.getActivityId(),
                job.getCreatedAt(),
                workoutAt,
                job.isActive());
    }

    /**
     * The message key to show, or null. A row written before the column held keys has an English
     * sentence in it, and shows the generic failure in the athlete's language instead (S-190).
     */
    public String errorKey() {
        if (errorMessage == null) {
            return null;
        }
        return ImportJob.ERROR_KEYS.contains(errorMessage) ? errorMessage : ImportJob.FAILED_KEY;
    }
}
