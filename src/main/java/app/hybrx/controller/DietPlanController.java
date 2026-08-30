package app.hybrx.controller;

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

import app.hybrx.dto.DietToday;
import app.hybrx.dto.UploadedImage;
import app.hybrx.dto.WrittenDiet;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.AthleteClock;
import app.hybrx.service.DietPlanStore;
import app.hybrx.service.DietVisionService;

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

    private final DietVisionService scanner;
    private final PhotoUploadLimit photoLimit;
    private final PhotoIntake intake;
    private final DietPlanStore store;
    private final AthleteClock clock;
    private final CurrentUserProvider currentUser;

    public DietPlanController(DietVisionService scanner, DietPlanStore store, AthleteClock clock,
            CurrentUserProvider currentUser,
            PhotoUploadLimit photoLimit,
            PhotoIntake intake) {
        this.photoLimit = photoLimit;
        this.intake = intake;
        this.scanner = scanner;
        this.store = store;
        this.clock = clock;
        this.currentUser = currentUser;
    }

    @GetMapping("/diet")
    public String page(Model model) {
        UUID userId = currentUser.get().id();
        WrittenDiet plan = store.current(userId);
        model.addAttribute("diet", plan);
        // What to eat today, read against the athlete's own clock rather than the server's - the
        // whole point of the box is that it says which meal is next, and "next" is a local question.
        java.time.ZoneId zone = clock.zoneOf(userId);
        model.addAttribute("dietToday", DietToday.of(plan,
                clock.dayOfEating(zone).getDayOfWeek(), java.time.LocalTime.now(zone)));
        model.addAttribute("dietScanAvailable", scanner.isAvailable());
        return "diet/index";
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
        // Prima di leggere il file, non dopo. Il tetto AI conta le chiamate al modello e arriva
        // quando la foto e' gia' tutta nell'heap; questo bounda proprio quei megabyte.
        if (photoLimit.blocks(currentUser.get().id(), photos)) {
            redirect.addFlashAttribute("dietError", "photo.error.tooMany");
            return "redirect:/diet";
        }
        PhotoIntake.Taken taken = read(photos);
        if (taken.refused()) {
            redirect.addFlashAttribute("dietError", taken.errorKey());
            return "redirect:/diet";
        }
        String errorKey = scanner.scan(currentUser.get().id(), taken.images());
        if (errorKey != null) {
            redirect.addFlashAttribute("dietError", errorKey);
        } else {
            redirect.addFlashAttribute("dietSuccess", "diet.scan.saved");
        }
        return "redirect:/diet";
    }

    /**
     * Updates one meal of the current plan without accepting either a plan id or a user id from
     * the request. The day and the ordinal identify a row only inside the authenticated athlete's
     * latest plan; the store validates both again before writing the complete normalized document.
     */
    @PostMapping("/diet/meal")
    public String updateMeal(@RequestParam(defaultValue = "") String day,
            @RequestParam int mealIndex,
            @RequestParam String name,
            @RequestParam(defaultValue = "") String alternative,
            @RequestParam(value = "food", required = false) List<String> foods,
            @RequestParam(value = "amount", required = false) List<String> amounts,
            RedirectAttributes redirect) {
        boolean updated = store.updateMeal(currentUser.get().id(), day, mealIndex, name,
                alternative, foods, amounts);
        redirect.addFlashAttribute(updated ? "dietSuccess" : "dietError",
                updated ? "diet.edit.saved" : "diet.edit.error");
        return "redirect:/diet";
    }

    /**
     * The uploaded parts as bytes.
     *
     * <p>An unreadable part is skipped rather than failing the request: one page of six that the
     * browser could not send should not lose the other five, and the service refuses an empty list
     * with a message the athlete can act on.
     */
    /**
     * The uploads, checked before they are read: see {@link PhotoIntake}.
     *
     * <p>The loop that used to live here called {@code getBytes()} on everything and judged it after,
     * so an oversized request was copied into the heap in full and then refused. It was also written
     * out five times, once per controller that takes a photograph.
     */
    private PhotoIntake.Taken read(List<MultipartFile> photos) {
        return intake.from(photos);
    }
}
