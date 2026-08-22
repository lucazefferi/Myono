package app.koraei.dto;



import app.koraei.model.ImportJob;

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
 * @param errorMessage a short, non-technical explanation when the import failed
 * @param activityId   the workout created, once the job succeeds
 * @param active       whether the client should keep polling
 */
public record ImportJobView(
        UUID id,
        String filename,
        String status,
        String errorMessage,
        UUID activityId,
        Instant createdAt,
        Instant finishedAt,
        boolean active) {

    public static ImportJobView from(ImportJob job) {
        return new ImportJobView(
                job.getId(),
                job.getOriginalFilename(),
                job.getStatus().name(),
                job.getErrorMessage(),
                job.getActivityId(),
                job.getCreatedAt(),
                job.getFinishedAt(),
                job.isActive());
    }
}
