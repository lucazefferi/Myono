package app.koraei.controller;

import app.koraei.security.CurrentUserProvider;
import app.koraei.service.TrainingPlanService;
import java.util.UUID;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The gym routine's own page: view it, and change it one piece at a time.
 *
 * <p>Plain form posts and redirects, no JavaScript. The Content-Security-Policy allows no inline
 * handlers, and a routine that stops being editable when a script fails to load would be a poor
 * trade for an animation.
 *
 * <p>No method takes a user id from the request. It always comes from the security context, and the
 * service reaches days and exercises through the caller's own plan — so an id belonging to somebody
 * else's routine is simply not found (spec §7.6).
 */
@Controller
public class TrainingPlanController {

    /** Every action returns here; the fragment scrolls back to the day being worked on. */
    private static final String PAGE = "redirect:/plan";

    private final TrainingPlanService plans;
    private final CurrentUserProvider currentUser;

    public TrainingPlanController(TrainingPlanService plans, CurrentUserProvider currentUser) {
        this.plans = plans;
        this.currentUser = currentUser;
    }

    @GetMapping("/plan")
    public String page(Model model) {
        model.addAttribute("plan", plans.find(currentUser.get().id()).orElse(null));
        return "plan/index";
    }

    @PostMapping("/plan/rename")
    public String rename(@RequestParam String name) {
        plans.rename(currentUser.get().id(), name);
        return PAGE;
    }

    @PostMapping("/plan/days")
    public String addDay(@RequestParam(required = false) String name) {
        plans.addDay(currentUser.get().id(), name);
        return PAGE;
    }

    @PostMapping("/plan/days/{dayId}/delete")
    public String removeDay(@PathVariable UUID dayId) {
        plans.removeDay(currentUser.get().id(), dayId);
        return PAGE;
    }

    @PostMapping("/plan/days/{dayId}/exercises")
    public String addExercise(@PathVariable UUID dayId,
            @RequestParam String name,
            @RequestParam(required = false) Short sets,
            @RequestParam(required = false) String reps,
            @RequestParam(required = false) Short restSeconds,
            @RequestParam(required = false) String notes) {
        plans.addExercise(currentUser.get().id(), dayId, name, sets, reps, restSeconds, notes);
        return PAGE + "#day-" + dayId;
    }

    @PostMapping("/plan/days/{dayId}/exercises/{exerciseId}/delete")
    public String removeExercise(@PathVariable UUID dayId, @PathVariable UUID exerciseId) {
        plans.removeExercise(currentUser.get().id(), dayId, exerciseId);
        return PAGE + "#day-" + dayId;
    }

    @PostMapping("/plan/delete")
    public String delete() {
        plans.delete(currentUser.get().id());
        return PAGE;
    }
}
