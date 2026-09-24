package app.hybrx.service;



import app.hybrx.dto.ImportJobView;
import app.hybrx.repository.ImportJobRepository;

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
}
