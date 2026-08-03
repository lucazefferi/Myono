package app.koraei.controller;



import app.koraei.dto.UploadResult;
import app.koraei.dto.UploadedFile;
import app.koraei.security.CurrentUser;
import app.koraei.security.CurrentUserProvider;
import app.koraei.dto.ImportJobView;
import app.koraei.service.DailyEnergyService;
import app.koraei.service.DashboardCommentService;
import app.koraei.service.DashboardService;
import app.koraei.service.ImportJobService;
import app.koraei.service.UploadService;
import app.koraei.service.strava.StravaProperties;
import app.koraei.service.strava.StravaSubscription;
import app.koraei.service.strava.StravaSyncService;
import app.koraei.util.RateLimiter;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;


/**
 * Upload page and job list (RF-04, RF-05, RF-06).
 *
 * <p>The POST does only what must happen while the athlete waits — validate, hash, store, enqueue —
 * and returns immediately. Parsing happens on a worker, and the page reports progress by polling
 * the fragment below (spec §8.2).
 */
@Controller
public class ImportController {

    /** Matches the servlet multipart limits; enforced here to give a proper message. */
    public static final int MAX_FILES_PER_REQUEST = 20;

    private final UploadService uploadService;
    private final ImportJobService importJobs;
    private final DashboardService dashboard;
    private final CurrentUserProvider currentUserProvider;
    private final RateLimiter rateLimiter;
    private final long uploadsPerHour;
    private final StravaSyncService stravaSync;
    private final StravaProperties stravaProperties;
    private final StravaSubscription stravaSubscription;
    private final CurrentAthlete athlete;
    private final DailyEnergyService dailyEnergy;
    private final DashboardCommentService boxComments;

    public ImportController(
            UploadService uploadService,
            ImportJobService importJobs,
            DashboardService dashboard,
            CurrentUserProvider currentUserProvider,
            RateLimiter rateLimiter,
            StravaSyncService stravaSync,
            StravaProperties stravaProperties,
            StravaSubscription stravaSubscription,
            CurrentAthlete athlete,
            DailyEnergyService dailyEnergy,
            DashboardCommentService boxComments,
            @Value("${app.ratelimit.uploads-per-hour:10}") long uploadsPerHour) {
        this.uploadService = uploadService;
        this.importJobs = importJobs;
        this.dashboard = dashboard;
        this.currentUserProvider = currentUserProvider;
        this.rateLimiter = rateLimiter;
        this.uploadsPerHour = uploadsPerHour;
        this.stravaSync = stravaSync;
        this.stravaProperties = stravaProperties;
        this.stravaSubscription = stravaSubscription;
        this.athlete = athlete;
        this.dailyEnergy = dailyEnergy;
        this.boxComments = boxComments;
    }

    @GetMapping("/import")
    public String importPage(Model model) {
        CurrentUser user = currentUserProvider.get();
        model.addAttribute("jobs", importJobs.recentFor(user.id()));
        model.addAttribute("maxFiles", MAX_FILES_PER_REQUEST);
        model.addAttribute("stravaEnabled", stravaProperties.enabled());
        model.addAttribute("stravaConnection", athlete.stravaConnection());
        // Whether Strava is pushing, which until now only the server log knew. An athlete whose
        // workouts were only arriving when they pressed a button had no way to tell that from a
        // quiet week, and the setting that turns it on is the operator's, not theirs.
        model.addAttribute("stravaPushActive", stravaSubscription.registered());
        return "importer/index";
    }

    @PostMapping("/import")
    public String upload(
            @RequestParam("files") List<MultipartFile> files, RedirectAttributes redirectAttributes) {

        CurrentUser user = currentUserProvider.get();

        // Per-athlete limit (spec §7.9): the cost of an upload is not the request but the parsing
        // it queues, so the ceiling belongs here rather than on bandwidth.
        if (!rateLimiter.tryConsume("upload:user:" + user.id(), uploadsPerHour, Duration.ofHours(1))) {
            redirectAttributes.addFlashAttribute("errorKey", "import.upload.rate-limited");
            return "redirect:/import";
        }

        List<MultipartFile> submitted = files.stream().filter(file -> !file.isEmpty()).toList();
        if (submitted.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorKey", "import.upload.none-selected");
            return "redirect:/import";
        }
        if (submitted.size() > MAX_FILES_PER_REQUEST) {
            redirectAttributes.addFlashAttribute("errorKey", "import.upload.too-many");
            return "redirect:/import";
        }

        List<UploadResult> results = uploadService.queue(user.id(), toUploadedFiles(submitted));
        redirectAttributes.addFlashAttribute("results", results);
        return "redirect:/import";
    }

    /**
     * Reads the multipart payload into plain records at the edge of the application.
     *
     * <p>Keeping {@code MultipartFile} in the controller is what lets the service be reused by the
     * provider webhooks planned in spec §16.1, where no multipart request exists.
     */
    private List<UploadedFile> toUploadedFiles(List<MultipartFile> files) {
        return files.stream().map(file -> {
            try {
                return new UploadedFile(file.getOriginalFilename(), file.getBytes());
            } catch (IOException e) {
                throw new UncheckedIOException("Cannot read uploaded file", e);
            }
        }).toList();
    }

    /**
     * The job list, re-rendered by the page's polling — and, on the one response where the last
     * job has just finished, the dashboard hero along with it.
     *
     * <p>Returns the same Thymeleaf fragments the full page uses, so the markup for a job row and
     * for the readiness ring each exist in exactly one place (spec §10.3).
     *
     * <p>The second half of that needs explaining. An import changes an athlete's training load,
     * so it changes their readiness score — but only the job list was refreshing. The athlete
     * watched a job turn COMPLETED while the ring above it still showed the figures from before
     * the import, and nothing but a manual reload would fix it.
     *
     * <p>How this knows the import just finished, without any client-side state: the page only
     * polls while a job is running. So a poll that finds nothing running is, by construction, the
     * poll immediately after the last one finished. That is the moment to send the hero back.
     *
     * <p>The cost is one extra query on one request per import. Refreshing the hero on every poll
     * would have been simpler to write and would have recomputed the dashboard every three
     * seconds for the whole duration of an import.
     *
     * @param currentUrl the page the poll came from, sent by HTMX. The standalone {@code /import}
     *     page has no readiness ring on it, and an out-of-band swap aimed at an element that is not
     *     there is an error HTMX reports to the console — so the hero only goes back to the
     *     dashboard, which is the only page that can receive it
     */
    @GetMapping("/import/jobs-fragment")
    public String jobsFragment(
            @RequestHeader(value = "HX-Current-URL", required = false) String currentUrl,
            Model model) {

        CurrentUser user = currentUserProvider.get();
        List<ImportJobView> jobs = importJobs.recentFor(user.id());
        model.addAttribute("jobs", jobs);

        boolean stillWorking = jobs.stream().anyMatch(ImportJobView::active);
        boolean refreshHero = !stillWorking && showsTheHero(currentUrl);
        model.addAttribute("refreshHero", refreshHero);
        if (refreshHero) {
            // The importer already evicted this athlete's cached figures, so this recomputes.
            model.addAttribute("summary", dashboard.summaryFor(user.id()));
            model.addAttribute("displayName", user.displayName());
            // Everything else the hero reads. It is not decoration: the ring now carries the
            // coach's reading of the week under it and the training-spend tile beside it, and a
            // fragment rendered without them either throws on a null or - worse, because it looks
            // deliberate - swaps the personalised paragraph out for the generic fallback sentence
            // at the exact moment an import made it wrong.
            model.addAttribute("energy", dailyEnergy.today(
                    user.id(), athlete.profile().orElse(null), athlete.stravaConnection() != null));
            model.addAttribute("boxComments", boxComments.stored(user.id()));
            // The import just changed the figures the advice was written about, so LOAD comes back
            // on this list and the swapped-in fragment asks for a rewrite itself - which is the
            // behaviour asked for: a new workout lands, the coach speaks about that workout.
            model.addAttribute("boxPending", boxComments.needingAdvice(user.id()));
        }
        return "fragments/import-jobs :: jobListRefresh";
    }

    /**
     * The Strava card, re-rendered by its own polling while a sync runs.
     *
     * <p>Same server-decides pattern as the job list above: the fragment only carries the
     * hx-trigger attribute while a sync is believed to be running (SYNCING and younger than the
     * cooldown — see {@code StravaConnection#syncInProgress}), so the browser stops asking as
     * soon as the card comes back settled, and a row stranded by a dead worker cannot keep every
     * open page polling forever.
     */
    @GetMapping("/import/strava-fragment")
    public String stravaFragment(Model model) {
        CurrentUser user = currentUserProvider.get();
        model.addAttribute("stravaEnabled", stravaProperties.enabled());
        model.addAttribute("stravaConnection", athlete.stravaConnection());
        // Whether Strava is pushing, which until now only the server log knew. An athlete whose
        // workouts were only arriving when they pressed a button had no way to tell that from a
        // quiet week, and the setting that turns it on is the operator's, not theirs.
        model.addAttribute("stravaPushActive", stravaSubscription.registered());
        return "fragments/strava-card :: stravaCard";
    }

    /**
     * Whether the page that polled us is one that has a readiness ring to update.
     *
     * <p>Matched on the path only. The header is client-supplied, so it is treated as a hint about
     * what to render and never as an instruction: the worst a forged value can do is ask for a
     * fragment of the caller's own dashboard, which they can load anyway.
     */
    private boolean showsTheHero(String currentUrl) {
        if (currentUrl == null) {
            return false;
        }
        try {
            String path = java.net.URI.create(currentUrl).getPath();
            return "/".equals(path) || "/dashboard".equals(path);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
