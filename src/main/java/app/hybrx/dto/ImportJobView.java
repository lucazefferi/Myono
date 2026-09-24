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
 * <p>It was also the response shape of {@code GET /api/import-jobs}, which was removed in the
 * August 2026 sweep: nothing had ever called it — the page polls the HTML fragment — and an
 * authenticated route that serves nobody is attack surface and maintenance for free. The shape
 * stays, so putting the endpoint back the day there is a native app is one file.
 *
 * @param status       current state, as a plain string for JSON friendliness
 * @param errorMessage what the job recorded when it failed: a message key (see {@link #errorKey()})
 * @param activityId   the workout created, once the job succeeds
 * @param active       whether the client should keep polling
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
