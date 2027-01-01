package app.myono.controller;

import app.myono.security.CurrentUserProvider;
import app.myono.service.FinishedPlans;
import jakarta.servlet.http.HttpSession;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** «12 settimane finite» (01/01): what the plan changed, and the new cards, which start only after the yes on the proposal. */
@Controller
public class FinishedPlanController {

    static final String PAGE = "/piani/finito/";

    private final FinishedPlans finished;
    private final NewPlanController creation;
    private final CurrentUserProvider currentUser;
    private final CurrentAthlete athlete;

    public FinishedPlanController(FinishedPlans finished, NewPlanController creation, CurrentUserProvider currentUser,
            CurrentAthlete athlete) {
        this.finished = finished;
        this.creation = creation;
        this.currentUser = currentUser;
        this.athlete = athlete;
    }

    @GetMapping("/piani/finito/{planId}")
    public String page(@PathVariable UUID planId, Locale locale, Model model, RedirectAttributes redirect) {
        var plan = finished.of(currentUser.get().id(), planId, athlete.now(), locale);
        if (plan.isEmpty()) {
            return gone(redirect);
        }
        model.addAttribute("finished", plan.get());
        model.addAttribute("backTo", "/dashboard");
        model.addAttribute("backExact", true);
        model.addAttribute("barHidden", true);
        model.addAttribute("footerHidden", true);
        return "training/plan-finished";
    }

    /** «Prepara le schede nuove»: the proposal, from the answers of the plan that ended. */
    @PostMapping("/piani/finito/{planId}")
    public String again(@PathVariable UUID planId, HttpSession session, RedirectAttributes redirect) {
        return finished.answersAfter(currentUser.get().id(), planId, athlete.now())
                .map(answers -> creation.propose(answers, session, redirect)).orElseGet(() -> gone(redirect));
    }

    private static String gone(RedirectAttributes redirect) {
        redirect.addFlashAttribute("planError", "trainingPlan.error.gone");
        return "redirect:/piani";
    }
}
