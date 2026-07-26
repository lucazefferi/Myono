package app.koraei.importer.event;

import java.util.UUID;

/**
 * Published when an import completes successfully.
 *
 * <p>An in-process event rather than direct calls, so the importer does not need to know who cares
 * (spec §4.4). Today the analytics module listens to drop the athlete's cached dashboard figures;
 * later the AI module may want to react too. Neither requires touching this class or the importer.
 *
 * @param userId     whose data changed — the cache key that needs evicting
 * @param activityId the workout that was created
 */
public record ActivityImportedEvent(UUID userId, UUID activityId) {
}
