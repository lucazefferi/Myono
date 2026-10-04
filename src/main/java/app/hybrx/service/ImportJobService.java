package app.hybrx.service;



import app.hybrx.dto.ImportJobView;
import app.hybrx.model.ImportJob;
import app.hybrx.repository.ActivityRepository;
import app.hybrx.repository.ImportJobRepository;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read side of the import queue, for the UI and the JSON API.
 *
 * <p>Every method takes the athlete's id and filters by it. The list an athlete sees can only ever
 * contain their own jobs — not because the caller remembers to filter, but because there is no
 * method here that could return anything else (spec §7.6).
 */
@Service
public class ImportJobService {

    /** Jobs shown in the recent list; enough to cover a full 20-file batch plus context. */
    private static final int RECENT_LIMIT = 30;

    private final ImportJobRepository jobs;
    private final ActivityRepository activities;

    public ImportJobService(ImportJobRepository jobs, ActivityRepository activities) {
        this.jobs = jobs;
        this.activities = activities;
    }

    /**
     * Most recent jobs for one athlete, newest first, each with the start of its workout.
     *
     * <p>The workouts are read in one query for the whole list, not one per row: the list is up to
     * thirty rows and is asked for again every three seconds while an import runs. None at all when no
     * job has an activity yet.
     */
    @Transactional(readOnly = true)
    public List<ImportJobView> recentFor(UUID userId) {
        List<ImportJob> recent = jobs.findByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(0, RECENT_LIMIT));
        List<UUID> imported = recent.stream().map(ImportJob::getActivityId).filter(Objects::nonNull).toList();
        Map<UUID, Instant> startOf = new HashMap<>();
        if (!imported.isEmpty()) {
            activities.findByUserIdAndIdIn(userId, imported)
                    .forEach(workout -> startOf.put(workout.getId(), workout.getStartTime()));
        }
        return recent.stream()
                .map(job -> ImportJobView.from(job, startOf.get(job.getActivityId())))
                .toList();
    }
}
