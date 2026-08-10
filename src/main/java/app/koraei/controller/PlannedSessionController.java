package app.koraei.controller;

import java.util.UUID;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.koraei.dto.PlannedSessionForm;
import app.koraei.model.SportType;
import app.koraei.security.CurrentUser;
import app.koraei.security.CurrentUserProvider;
import app.koraei.service.PlannedSessionService;
import app.koraei.service.TrainingPlanService;

/**
 * The athlete's agenda: sessions they intend to do, on days.
 *
 * <p>Its own page rather than a form on the dashboard. The dashboard answers "what now" in one line;
 * planning a week is a different activity, done sitting down on a Sunday, and it needs room for the
 * week behind as well as the week ahead.
 *
 * <p>Plain form posts and redirects, no HTMX. Every action here changes which sessions exist, which
 * changes the dashboard's cached figures and the coach's context — so the honest answer to any of
 * them is the page again, freshly read. A partial swap would leave the athlete looking at a list
 * that agreed with itself and with nothing else.
 *
 * <p>Nothing here costs an AI interaction. Writing down Thursday is not a question for a model.
 */
@Controller
public class PlannedSessionController {

    private final PlannedSessionService planned;
    private final TrainingPlanService plans;
    private final CurrentUserProvider currentUserProvider;

    public PlannedSessionController(PlannedSessionService planned, TrainingPlanService plans,
            CurrentUserProvider currentUserProvider) {
        this.planned = planned;
        this.plans = plans;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping("/planned")
    public String agenda(Model model) {
        CurrentUser user = currentUserProvider.get();
        model.addAttribute("planned", planned.agenda(user.id()));
        // "today" is not set here: ThemeAdvice puts the athlete's own today on every page, from the
        // one profile read it already makes. Deciding it here as well would be a second answer to
        // "what day is it for this person" for somebody to change independently of the first.
        model.addAttribute("sports", SportType.selectable());
        // Offered as a choice on the form, so a gym session can point at the routine to follow.
        model.addAttribute("plans", plans.all(user.id()));
        return "training/planned";
    }

    /**
     * Writes one down.
     *
     * <p>Every field arrives as a string and is parsed in the service: four of the seven are
     * optional, and an empty input bound onto a {@code LocalTime} is a 400 page rather than a
     * sentence the athlete can read.
     */
    @PostMapping("/planned")
    public String add(
            @RequestParam(required = false) String day,
            @RequestParam(required = false) String time,
            @RequestParam(required = false) String sport,
            @RequestParam(required = false) String distanceKm,
            @RequestParam(required = false) String durationMin,
            @RequestParam(required = false) String planId,
            @RequestParam(required = false) String note,
            RedirectAttributes redirect) {

        CurrentUser user = currentUserProvider.get();
        String errorKey = planned.schedule(user.id(),
                new PlannedSessionForm(day, time, sport, distanceKm, durationMin, planId, note));
        return answer(errorKey, "planned.saved", redirect);
    }

    /** Moves or re-describes one. Same parsing, same answers. */
    @PostMapping("/planned/{sessionId}")
    public String edit(@PathVariable UUID sessionId,
            @RequestParam(required = false) String day,
            @RequestParam(required = false) String time,
            @RequestParam(required = false) String sport,
            @RequestParam(required = false) String distanceKm,
            @RequestParam(required = false) String durationMin,
            @RequestParam(required = false) String planId,
            @RequestParam(required = false) String note,
            RedirectAttributes redirect) {

        CurrentUser user = currentUserProvider.get();
        String errorKey = planned.update(user.id(), sessionId,
                new PlannedSessionForm(day, time, sport, distanceKm, durationMin, planId, note));
        return answer(errorKey, "planned.saved", redirect);
    }

    /**
     * Deciding not to do it.
     *
     * <p>Kept as a skipped session rather than deleted, because three skipped strength sessions is
     * something the coach needs to see and a deleted row is a week that looks unplanned.
     */
    @PostMapping("/planned/{sessionId}/skip")
    public String skip(@PathVariable UUID sessionId, RedirectAttributes redirect) {
        planned.skip(currentUserProvider.get().id(), sessionId);
        return answer(null, "planned.skipped", redirect);
    }

    /** Back to planned, for a skip made by mistake. */
    @PostMapping("/planned/{sessionId}/reopen")
    public String reopen(@PathVariable UUID sessionId, RedirectAttributes redirect) {
        planned.reopen(currentUserProvider.get().id(), sessionId);
        return answer(null, "planned.reopened", redirect);
    }

    /**
     * Removes it entirely — for one written down by mistake.
     *
     * <p>An id that is not this athlete's changes nothing and says nothing in particular. There is
     * no answer here worth guessing for.
     */
    @PostMapping("/planned/{sessionId}/delete")
    public String remove(@PathVariable UUID sessionId, RedirectAttributes redirect) {
        planned.remove(currentUserProvider.get().id(), sessionId);
        return answer(null, "planned.deleted", redirect);
    }

    /** One place deciding what a redirect carries, so no action forgets to say what happened. */
    private String answer(String errorKey, String successKey, RedirectAttributes redirect) {
        if (errorKey != null) {
            redirect.addFlashAttribute("plannedError", errorKey);
        } else {
            redirect.addFlashAttribute("successKey", successKey);
        }
        return "redirect:/planned";
    }
}
