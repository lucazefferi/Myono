package app.myono.controller;



import app.myono.dto.UploadResult;
import app.myono.dto.UploadedFile;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.ActivityService;
import app.myono.service.ImportJobService;
import app.myono.service.UploadService;
import app.myono.util.RateLimiter;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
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

    /**
     * File .FIT in un invio, al massimo: 5 dal 26/11 (Luca: «Abbassa numero massimo file fit a 5, ora è 20»; erano 20
     * dalla specifica). Il selettore della pagina lo porta ({@code data-files-most}) e l'handler lo chiede prima del tetto
     * degli invii, senza aprire un file.
     */
    public static final int MAX_FILES_PER_REQUEST = 5;

    private final UploadService uploadService;
    private final ImportJobService importJobs;
    private final CurrentUserProvider currentUserProvider;
    private final RateLimiter rateLimiter;
    private final long uploadsPerHour;
    private final ActivityService activities;

    public ImportController(
            UploadService uploadService,
            ImportJobService importJobs,
            CurrentUserProvider currentUserProvider,
            RateLimiter rateLimiter,
            @Value("${app.ratelimit.uploads-per-hour:10}") long uploadsPerHour,
            ActivityService activities) {
        this.activities = activities;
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
        // What the phone sends lives on /connections, which is the page the menu points at. This
        // page is the upload of files by hand and nothing else.
        return "importer/index";
    }

    @PostMapping("/import")
    public String upload(
            @RequestParam("files") List<MultipartFile> files, RedirectAttributes redirectAttributes) {

        CurrentUser user = currentUserProvider.get();

        // Il numero prima di tutto (25/11): più file di quelli che un invio prende non consumano il tetto dell'ora e non
        // si apre nessuno. Fino ad allora il conto veniva dopo il tetto, e un invio rifiutato ne prendeva un posto.
        List<MultipartFile> submitted = files.stream().filter(file -> !file.isEmpty()).toList();
        if (submitted.size() > MAX_FILES_PER_REQUEST) {
            redirectAttributes.addFlashAttribute("errorKey", "import.upload.too-many");
            return "redirect:/import";
        }

        // Per-athlete limit (spec §7.9): the cost of an upload is not the request but the parsing
        // it queues, so the ceiling belongs here rather than on bandwidth.
        if (!rateLimiter.tryConsumeFor(user.id(), "upload", uploadsPerHour, Duration.ofHours(1))) {
            redirectAttributes.addFlashAttribute("errorKey", "import.upload.rate-limited");
            return "redirect:/import";
        }

        if (submitted.isEmpty()) {
            redirectAttributes.addFlashAttribute("errorKey", "import.upload.none-selected");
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
     * Un file .FIT per un allenamento scelto, dal «+» della sua riga sulla home (Luca, 13/10: «carica file fit [...]
     * associandoli a quell'allenamento così che coach possa valutarli»). Le regole di ogni caricamento - il ritmo
     * all'ora, la misura letta prima del file, il tetto del giorno, il file buttato dopo la lettura - e in più la riga:
     * il lavoro porta l'allenamento, e la lettura unisce il file a lui anche fuori dalla finestra di tempo in cui due
     * registrazioni si cercano da sole ({@code DuplicateWorkoutMerge.mergeOnto}).
     *
     * <p>L'allenamento deve essere dell'atleta ({@link ActivityService#requireOwned}: uno che non lo è risponde come
     * uno che non c'è), e la lettura lo ricontrolla da sé. La risposta torna da dove si è partiti, accanto al comando
     * di quell'allenamento ({@code dataFor}, {@code dataKey}): in cima alla pagina non la vedeva nessuno. Dalla home su
     * «Attività recenti»; dal 24/10 anche dalla pagina dell'allenamento ({@code from}: {@code attivita} la pagina
     * dell'attività, {@code seduta} quella della seduta di palestra dietro di lei), con un valore noto e non un
     * indirizzo, come {@code from} di {@code POST /events}.
     */
    @PostMapping("/import/onto/{activityId}")
    public String uploadOnto(@PathVariable UUID activityId,
            @RequestParam(name = "file", required = false) MultipartFile file,
            @RequestParam(required = false) String from, RedirectAttributes redirect) {
        CurrentUser user = currentUserProvider.get();
        activities.requireOwned(activityId, user.id());
        redirect.addFlashAttribute("dataFor", activityId);
        String back = "redirect:" + backFrom(from, activityId, user.id());
        if (!rateLimiter.tryConsumeFor(user.id(), "upload", uploadsPerHour, Duration.ofHours(1))) {
            redirect.addFlashAttribute("dataKey", "import.upload.rate-limited");
            return back;
        }
        if (file == null || file.isEmpty()) {
            redirect.addFlashAttribute("dataKey", "import.upload.none-selected");
            return back;
        }
        UploadResult result = file.getSize() > UploadService.maxFileBytes()
                ? uploadService.tooLarge(file.getOriginalFilename())
                : uploadService.queueOnto(user.id(), toUploadedFile(file), activityId);
        redirect.addFlashAttribute("dataKey", result.outcome() == UploadResult.Outcome.QUEUED
                ? "activity.addData.fit.queued" : result.messageKey());
        return back;
    }

    /**
     * Dove torna un .FIT caricato su un allenamento: la pagina da cui si è partiti, sull'ancora del comando
     * ({@code #dati}). Una seduta che non c'è più dietro alla riga torna sulla pagina della riga.
     */
    private String backFrom(String from, UUID activityId, UUID userId) {
        if ("attivita".equals(from)) {
            return "/activities/" + activityId + "#dati";
        }
        if ("seduta".equals(from)) {
            return activities.sessionBehind(userId, activityId).map(session -> "/sessions/" + session + "#dati")
                    .orElse("/activities/" + activityId + "#dati");
        }
        return "/dashboard#last-session";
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
