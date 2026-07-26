package app.koraei.importer.dto;

import app.koraei.importer.model.ImportJob;

import java.time.Instant;
import java.util.UUID;

/**
 * What the UI and the JSON API are told about an import job.
 *
 * <p>A view model rather than the entity, so templates cannot reach internals such as the stored
 * file path or the content hash (spec §4.4). It is also the response shape of {@code
 * GET /api/import-jobs}, which exists from day one so a future SPA starts from a contract that has
 * already been exercised in production (spec §4.6).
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
