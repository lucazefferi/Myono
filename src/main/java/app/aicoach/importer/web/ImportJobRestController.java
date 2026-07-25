package app.aicoach.importer.web;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import app.aicoach.common.CurrentUser;
import app.aicoach.common.CurrentUserProvider;
import app.aicoach.importer.ImportJobService;
import app.aicoach.importer.ImportJobView;

/**
 * JSON view of the athlete's import jobs.
 *
 * <p>Exists alongside the HTML fragment on purpose (spec §4.6): the dynamic parts of the app are
 * born as REST endpoints so that extracting a separate frontend later starts from contracts already
 * proven in production, rather than from a fresh guess. Both share {@link ImportJobService}, so the
 * two views can never drift apart.
 *
 * <p>Note that CSRF protection stays enabled for {@code /api/**}: these endpoints are called by the
 * browser with the session cookie, which makes them exactly as forgeable as a form (spec §7.4).
 */
@RestController
@RequestMapping("/api/import-jobs")
public class ImportJobRestController {

    private final ImportJobService importJobs;
    private final CurrentUserProvider currentUserProvider;

    public ImportJobRestController(ImportJobService importJobs, CurrentUserProvider currentUserProvider) {
        this.importJobs = importJobs;
        this.currentUserProvider = currentUserProvider;
    }

    /**
     * @return the caller's most recent jobs; there is no parameter to request anyone else's, by
     *     construction (spec §7.6)
     */
    @GetMapping
    public List<ImportJobView> recent() {
        CurrentUser user = currentUserProvider.get();
        return importJobs.recentFor(user.id());
    }
}
