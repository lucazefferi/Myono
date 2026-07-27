package app.koraei.controller;

import app.koraei.security.CurrentUserProvider;
import app.koraei.service.TrainingPlanService;
import app.koraei.service.WorkoutSessionService;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The gym schedules: the library, the builder, and every edit to a template.
 *
 * <p>Plain form posts and redirects, no JavaScript required. The Content-Security-Policy allows no
 * inline handlers, and a builder that stops being editable when a script fails to load — in a gym,
 * on a bad connection — would be a poor trade for an animation. Magic Fill is the one enhancement
 * that uses script, and only to add a fake "analysing" pause in front of a plain form post that
 * already works without it.
 *
 * <p>No method takes a user id from the request. It always comes from the security context, and the
 * service reaches exercises and sets through the caller's own plan, so an id from somebody else's
 * schedule is simply not found (spec §7.6).
 *
 * <p>Running a schedule (Tracker) is a different aggregate with its own controller: once "Esegui"
 * copies the template into a session, this controller has nothing left to do with it.
 */
@Controller
public class TrainingPlanController {

    private final TrainingPlanService plans;
    private final WorkoutSessionService sessions;
    private final CurrentUserProvider currentUser;

    public TrainingPlanController(
            TrainingPlanService plans, WorkoutSessionService sessions, CurrentUserProvider currentUser) {
        this.plans = plans;
        this.sessions = sessions;
        this.currentUser = currentUser;
    }

    @GetMapping("/plans")
    public String list(Model model) {
        model.addAttribute("plans", plans.all(currentUser.get().id()));
        return "plan/list";
    }

    /**
     * One schedule.
     *
     * <p>A schedule that is not the caller's produces the same redirect as one that never existed:
     * telling the two apart would confirm that somebody else's id is real.
     */
    @GetMapping("/plans/{planId}")
    public String open(@PathVariable UUID planId, Model model) {
        return plans.find(currentUser.get().id(), planId)
                .map(plan -> {
                    model.addAttribute("plan", plan);
                    return "plan/index";
                })
                .orElse("redirect:/plans");
    }

    @PostMapping("/plans")
    public String create(@RequestParam(required = false) String name) {
        return plans.create(currentUser.get().id(), name)
                .map(id -> "redirect:/plans/" + id)
                .orElse("redirect:/plans");
    }

    @PostMapping("/plans/{planId}/rename")
    public String rename(@PathVariable UUID planId, @RequestParam String name) {
        plans.rename(currentUser.get().id(), planId, name);
        return "redirect:/plans/" + planId;
    }

    @PostMapping("/plans/{planId}/delete")
    public String delete(@PathVariable UUID planId) {
        plans.delete(currentUser.get().id(), planId);
        return "redirect:/plans";
    }

    /**
     * The mock "Magic Fill". The uploaded photo, if any arrived, is never read — see
     * {@link TrainingPlanService#magicFill}.
     */
    @PostMapping("/plans/{planId}/magic-fill")
    public String magicFill(@PathVariable UUID planId) {
        plans.magicFill(currentUser.get().id(), planId);
        return "redirect:/plans/" + planId;
    }

    @PostMapping("/plans/{planId}/exercises")
    public String addExercise(@PathVariable UUID planId, @RequestParam String name,
            @RequestParam(required = false) String notes) {
        plans.addExercise(currentUser.get().id(), planId, name, notes);
        return "redirect:/plans/" + planId;
    }

    @PostMapping("/plans/{planId}/exercises/{exerciseId}/delete")
    public String removeExercise(@PathVariable UUID planId, @PathVariable UUID exerciseId) {
        plans.removeExercise(currentUser.get().id(), planId, exerciseId);
        return "redirect:/plans/" + planId;
    }

    /**
     * Adds one set.
     *
     * <p>Every field is optional. Someone writing down "Panca piana" before they have decided the
     * weights should not be stopped by a required field, and a schedule half written is still a
     * schedule.
     */
    @PostMapping("/plans/{planId}/exercises/{exerciseId}/sets")
    public String addSet(@PathVariable UUID planId, @PathVariable UUID exerciseId,
            @RequestParam(required = false) String reps,
            @RequestParam(required = false) BigDecimal weightKg,
            @RequestParam(required = false) Short restSeconds) {
        plans.addSet(currentUser.get().id(), planId, exerciseId, reps, weightKg, restSeconds);
        return exercise(planId, exerciseId);
    }

    @PostMapping("/plans/{planId}/exercises/{exerciseId}/sets/{setId}/delete")
    public String removeSet(@PathVariable UUID planId, @PathVariable UUID exerciseId,
            @PathVariable UUID setId) {
        plans.removeSet(currentUser.get().id(), planId, exerciseId, setId);
        return exercise(planId, exerciseId);
    }

    /**
     * "Esegui Scheda": copies the template into a fresh session and opens the Tracker on it.
     *
     * <p>A schedule that is not the caller's, or one the service refuses for some other reason,
     * sends the athlete back to the library rather than into a broken tracker page.
     */
    @PostMapping("/plans/{planId}/execute")
    public String execute(@PathVariable UUID planId) {
        return sessions.start(currentUser.get().id(), planId)
                .map(sessionId -> "redirect:/sessions/" + sessionId)
                .orElse("redirect:/plans");
    }

    /** Back to the exercise just worked on, rather than the top of a long schedule. */
    private String exercise(UUID planId, UUID exerciseId) {
        return "redirect:/plans/" + planId + "#exercise-" + exerciseId;
    }
}
