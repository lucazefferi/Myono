package app.koraei.controller;

import java.util.UUID;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.koraei.security.CurrentUserProvider;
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

    private final DietPlanWriter diets;
    private final CurrentUserProvider currentUser;

    public DietPlanController(DietPlanWriter diets, CurrentUserProvider currentUser) {
        this.diets = diets;
        this.currentUser = currentUser;
    }

    @GetMapping("/diet")
    public String page(Model model) {
        UUID userId = currentUser.get().id();
        model.addAttribute("diet", diets.current(userId));
        model.addAttribute("dietAvailable", diets.isAvailable());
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
}
