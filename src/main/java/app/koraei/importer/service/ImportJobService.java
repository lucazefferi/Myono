package app.koraei.importer.service;

import app.koraei.importer.dto.ImportJobView;
import app.koraei.importer.repository.ImportJobRepository;

import java.util.List;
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

    public ImportJobService(ImportJobRepository jobs) {
        this.jobs = jobs;
    }

    /** Most recent jobs for one athlete, newest first. */
    @Transactional(readOnly = true)
    public List<ImportJobView> recentFor(UUID userId) {
        return jobs.findByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(0, RECENT_LIMIT))
                .stream()
                .map(ImportJobView::from)
                .toList();
    }

    /**
     * Whether any job is still queued or running.
     *
     * <p>The UI uses this to stop polling once everything has settled, instead of hitting the
     * server every three seconds forever (spec §10.3).
     */
    @Transactional(readOnly = true)
    public boolean hasActiveJobs(UUID userId) {
        return recentFor(userId).stream().anyMatch(ImportJobView::active);
    }
}
