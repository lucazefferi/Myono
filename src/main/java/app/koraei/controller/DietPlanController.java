package app.koraei.controller;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.koraei.dto.UploadedImage;
import app.koraei.security.CurrentUserProvider;
import app.koraei.service.DietPlanStore;
import app.koraei.service.DietVisionService;
import app.koraei.service.DietPlanWriter;

/**
 * The written eating plan.
 *
 * <p>A page rather than a card, because of what it holds: five meals, twenty dishes with their
 * weights, an alternative for each and a paragraph about what the plan is not. That is a page. The
 * nutrition monitor on the dashboard counts a day; this is what the day was supposed to be, and the
 * two are read at different times and for different reasons.
 *
 * <p>No method takes a user id from the request: it comes from the security context every time
 * (spec §7.6).
 */
@Controller
public class DietPlanController {

    private static final org.slf4j.Logger log =
            org.slf4j.LoggerFactory.getLogger(DietPlanController.class);

    private final DietPlanWriter diets;
    private final DietVisionService scanner;
    private final DietPlanStore store;
    private final CurrentUserProvider currentUser;

    public DietPlanController(DietPlanWriter diets, DietVisionService scanner, DietPlanStore store,
            CurrentUserProvider currentUser) {
        this.diets = diets;
        this.scanner = scanner;
        this.store = store;
        this.currentUser = currentUser;
    }

    @GetMapping("/diet")
    public String page(Model model) {
        UUID userId = currentUser.get().id();
        model.addAttribute("diet", store.current(userId));
        model.addAttribute("dietAvailable", diets.isAvailable());
        model.addAttribute("dietScanAvailable", scanner.isAvailable());
        return "diet/index";
    }

    /**
     * Asks the coach for a plan.
     *
     * <p>A plain post and a redirect rather than an HTMX swap, and not for want of trying to be
     * clever: writing a plan is one of the slowest calls this application makes, and what comes back
     * replaces the whole page. Swapping a fragment would mean holding the athlete on a page whose
     * every part is about to change.
     */
    @PostMapping("/diet")
    public String write(RedirectAttributes redirect) {
        String errorKey = diets.write(currentUser.get().id());
        if (errorKey != null) {
            redirect.addFlashAttribute("dietError", errorKey);
        }
        return "redirect:/diet";
    }

    /**
     * Reads the plan a nutritionist gave the athlete, from a photograph of it.
     *
     * <p>The photographs are read into memory here and never stored — same as the gym-schedule scan
     * and the meal pictures. Reading them happens before any transaction is opened, because the call
     * to the model takes seconds and a database connection held that long is one another athlete
     * cannot have.
     */
    @PostMapping("/diet/scan")
    public String scan(@RequestParam(value = "photo", required = false) List<MultipartFile> photos,
            RedirectAttributes redirect) {
        String errorKey = scanner.scan(currentUser.get().id(), read(photos));
        if (errorKey != null) {
            redirect.addFlashAttribute("dietError", errorKey);
        }
        return "redirect:/diet";
    }

    /**
     * The uploaded parts as bytes.
     *
     * <p>An unreadable part is skipped rather than failing the request: one page of six that the
     * browser could not send should not lose the other five, and the service refuses an empty list
     * with a message the athlete can act on.
     */
    private List<UploadedImage> read(List<MultipartFile> photos) {
        List<UploadedImage> images = new ArrayList<>();
        if (photos == null) {
            return images;
        }
        for (MultipartFile photo : photos) {
            if (photo == null || photo.isEmpty()) {
                continue;
            }
            try {
                images.add(new UploadedImage(photo.getContentType(), photo.getBytes()));
            } catch (IOException e) {
                log.warn("Could not read an uploaded diet sheet page: {}", e.toString());
            }
        }
        return images;
    }
}
