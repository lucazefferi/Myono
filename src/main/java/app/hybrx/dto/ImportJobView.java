package app.hybrx.dto;

import app.hybrx.model.ImportJob;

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
 * @param active       still pending or running: the fragment keeps polling while any job is
 */
public record ImportJobView(
        String filename,
        String status,
        String errorMessage,
        UUID activityId,
        Instant createdAt,
        boolean active) {

    public static ImportJobView from(ImportJob job) {
        return new ImportJobView(
                job.getOriginalFilename(),
                job.getStatus().name(),
                job.getErrorMessage(),
                job.getActivityId(),
                job.getCreatedAt(),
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
