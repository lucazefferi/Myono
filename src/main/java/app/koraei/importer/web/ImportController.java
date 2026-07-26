package app.koraei.importer.web;

import app.koraei.common.CurrentUser;
import app.koraei.common.CurrentUserProvider;
import app.koraei.common.ratelimit.RateLimiter;
import app.koraei.importer.dto.UploadResult;
import app.koraei.importer.service.ImportJobService;
import app.koraei.importer.service.UploadService;

import java.time.Duration;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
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
    private static final int MAX_FILES_PER_REQUEST = 20;

    private final UploadService uploadService;
    private final ImportJobService importJobs;
    private final CurrentUserProvider currentUserProvider;
    private final RateLimiter rateLimiter;
    private final long uploadsPerHour;

    public ImportController(
            UploadService uploadService,
            ImportJobService importJobs,
            CurrentUserProvider currentUserProvider,
            RateLimiter rateLimiter,
            @Value("${app.ratelimit.uploads-per-hour:10}") long uploadsPerHour) {
        this.uploadService = uploadService;
        this.importJobs = importJobs;
        this.currentUserProvider = currentUserProvider;
        this.rateLimiter = rateLimiter;
        this.uploadsPerHour = uploadsPerHour;
    }

    @GetMapping("/import")
    public String importPage(Model model) {
        CurrentUser user = currentUserProvider.get();
        model.addAttribute("jobs", importJobs.recentFor(user.id()));
        model.addAttribute("maxFiles", MAX_FILES_PER_REQUEST);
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

        List<UploadResult> results = uploadService.queue(user.id(), submitted);
        redirectAttributes.addFlashAttribute("results", results);
        return "redirect:/import";
    }

    /**
     * The job list on its own, re-rendered by the page's polling.
     *
     * <p>Returns the same Thymeleaf fragment the full page uses, so the markup for a job row exists
     * in exactly one place (spec §10.3).
     */
    @GetMapping("/import/jobs-fragment")
    public String jobsFragment(Model model) {
        CurrentUser user = currentUserProvider.get();
        model.addAttribute("jobs", importJobs.recentFor(user.id()));
        return "fragments/import-jobs :: jobList";
    }
}
