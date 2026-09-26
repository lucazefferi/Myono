package app.hybrx.controller;



import app.hybrx.dto.UploadResult;
import app.hybrx.dto.UploadedFile;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.ImportJobService;
import app.hybrx.service.UploadService;
import app.hybrx.util.RateLimiter;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.ArrayList;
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
    public static final int MAX_FILES_PER_REQUEST = 20;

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
        // Nothing about Strava here: the connection card and its polling live on /connections,
        // which is the page the menu points at. This page is the manual fallback and nothing else.
        return "importer/index";
    }

    @PostMapping("/import")
    public String upload(
            @RequestParam("files") List<MultipartFile> files, RedirectAttributes redirectAttributes) {

        CurrentUser user = currentUserProvider.get();

        // Per-athlete limit (spec §7.9): the cost of an upload is not the request but the parsing
        // it queues, so the ceiling belongs here rather than on bandwidth.
        if (!rateLimiter.tryConsumeFor(user.id(), "upload", uploadsPerHour, Duration.ofHours(1))) {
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

        // One file at a time, and a file over the limit is never read: its declared size is known
        // before a byte is copied. All of them read first and judged afterwards was twenty parts of
        // up to 25 MB in the heap at once, and ten such requests ended the process (scan S-014).
        List<UploadResult> results = new ArrayList<>();
        for (MultipartFile file : submitted) {
            results.add(file.getSize() > UploadService.maxFileBytes()
                    ? uploadService.tooLarge(file.getOriginalFilename())
                    : uploadService.queue(user.id(), List.of(toUploadedFile(file))).get(0));
        }
        redirectAttributes.addFlashAttribute("results", results);
        return "redirect:/import";
    }

    /**
     * Reads one part of the multipart payload into a plain record at the edge of the application.
     *
     * <p>Keeping {@code MultipartFile} in the controller is what lets the service be reused by the
     * provider webhooks planned in spec §16.1, where no multipart request exists.
     */
    private static UploadedFile toUploadedFile(MultipartFile file) {
        try {
            return new UploadedFile(file.getOriginalFilename(), file.getBytes());
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read uploaded file", e);
        }
    }

    /**
     * The job list, re-rendered by the page's polling, and nothing else.
     *
     * <p>Returns the same Thymeleaf fragment the full page uses, so the markup for a job row exists
     * in exactly one place (spec §10.3).
     *
     * <p><b>Non porta piu' l'anello della home.</b> Sulla risposta in cui l'ultimo job finiva
     * rimandava anche la hero della dashboard, come scambio fuori banda, perche' la lista dei job
     * stava sulla home e l'anello sopra di lei restava ai numeri di prima dell'importazione. Da
     * quando la lista sta solo su {@code /import} quel ramo non aveva piu' una strada: il polling
     * parte solo da quella pagina, e la hero si rimandava solo a una richiesta venuta dalla
     * dashboard. Tolto il 26/09 con il ridisegno della home (DECISIONI 2026-09-26 (1)): era codice
     * che nessuno eseguiva, e ogni attributo nuovo della hero andava ricordato anche qui.
     */
    @GetMapping("/import/jobs-fragment")
    public String jobsFragment(Model model) {
        CurrentUser user = currentUserProvider.get();
        model.addAttribute("jobs", importJobs.recentFor(user.id()));
        return "fragments/import-jobs :: jobList";
    }
}
