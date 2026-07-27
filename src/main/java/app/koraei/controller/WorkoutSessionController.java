package app.koraei.controller;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.koraei.dto.GymCoachReply;
import app.koraei.security.CurrentUserProvider;
import app.koraei.service.WorkoutSessionService;

/**
 * The Tracker: a workout in progress, and its finished recap.
 *
 * <p>Plain form posts and redirects, no JavaScript required — the same choice
 * {@link TrainingPlanController} makes, and for a stronger reason here: this is the page open on
 * an athlete's phone mid-set, on whatever Wi-Fi the gym has, and a control that stops working the
 * moment a script fails to load would be a poor trade for a smoother edit.
 *
 * <p>No method takes a user id from the request; it always comes from the security context, and
 * {@link WorkoutSessionService} reaches exercise logs and set logs only through the caller's own
 * session (spec §7.6).
 */
@Controller
public class WorkoutSessionController {

    private final WorkoutSessionService sessions;
    private final CurrentUserProvider currentUser;

    public WorkoutSessionController(WorkoutSessionService sessions, CurrentUserProvider currentUser) {
        this.sessions = sessions;
        this.currentUser = currentUser;
    }

    @GetMapping("/sessions/{sessionId}")
    public String open(@PathVariable UUID sessionId, Model model) {
        return sessions.find(currentUser.get().id(), sessionId)
                .map(session -> {
                    model.addAttribute("session", session);
                    return "session/index";
                })
                .orElse("redirect:/plans");
    }

    @PostMapping("/sessions/{sessionId}/exercises/{exerciseId}/sets/{setId}/update")
    public String updateSet(@PathVariable UUID sessionId, @PathVariable UUID exerciseId,
            @PathVariable UUID setId,
            @RequestParam(required = false) String reps,
            @RequestParam(required = false) BigDecimal weightKg,
            @RequestParam(required = false) Short restSeconds) {
        sessions.updateSet(currentUser.get().id(), sessionId, exerciseId, setId, reps, weightKg, restSeconds);
        return exercise(sessionId, exerciseId);
    }

    /**
     * The check-off, mid-workout.
     *
     * <p>A POST rather than a GET even though it is one boolean: it changes stored state, and a
     * link that a browser or a scanner may follow on its own must never do that.
     */
    @PostMapping("/sessions/{sessionId}/exercises/{exerciseId}/sets/{setId}/toggle")
    public String toggleSet(@PathVariable UUID sessionId, @PathVariable UUID exerciseId,
            @PathVariable UUID setId) {
        sessions.toggleSet(currentUser.get().id(), sessionId, exerciseId, setId);
        return exercise(sessionId, exerciseId);
    }

    @PostMapping("/sessions/{sessionId}/exercises/{exerciseId}/note")
    public String updateNote(@PathVariable UUID sessionId, @PathVariable UUID exerciseId,
            @RequestParam(required = false) String note) {
        sessions.updateExerciseNote(currentUser.get().id(), sessionId, exerciseId, note);
        return exercise(sessionId, exerciseId);
    }

    /**
     * "Chiedi al coach": one cached comment on this exercise's deviations.
     *
     * <p>The button that posts here is only shown once a set has actually changed, but the service
     * checks the same rule again rather than trusting the page — a stale tab must not be able to
     * spend a call on an exercise that has nothing to comment on.
     */
    @PostMapping("/sessions/{sessionId}/exercises/{exerciseId}/feedback")
    public String requestFeedback(@PathVariable UUID sessionId, @PathVariable UUID exerciseId,
            RedirectAttributes redirect) {
        flashIfRefused(sessions.requestExerciseFeedback(currentUser.get().id(), sessionId, exerciseId), redirect);
        return exercise(sessionId, exerciseId);
    }

    @PostMapping("/sessions/{sessionId}/notes")
    public String updateSessionNote(@PathVariable UUID sessionId, @RequestParam(required = false) String notes) {
        sessions.updateSessionNote(currentUser.get().id(), sessionId, notes);
        return "redirect:/sessions/" + sessionId;
    }

    /** "Termina Allenamento": closes the workout and asks the coach for one closing analysis. */
    @PostMapping("/sessions/{sessionId}/finish")
    public String finish(@PathVariable UUID sessionId, @RequestParam(required = false) String notes,
            RedirectAttributes redirect) {
        flashIfRefused(sessions.finish(currentUser.get().id(), sessionId, notes), redirect);
        return "redirect:/sessions/" + sessionId;
    }

    /**
     * Surfaces why the coach did not answer, for the one redirect that follows.
     *
     * <p>A refusal is not an error the athlete caused — a busy provider or a reached cap — so it
     * is shown once as a plain notice rather than silently leaving the "ask the coach" button in
     * place with no explanation.
     */
    private void flashIfRefused(Optional<GymCoachReply> reply, RedirectAttributes redirect) {
        reply.filter(r -> !r.isAnswered()).ifPresent(r -> redirect.addFlashAttribute("gymError", r.messageKey()));
    }

    /** Back to the exercise just worked on, rather than the top of a long workout. */
    private String exercise(UUID sessionId, UUID exerciseId) {
        return "redirect:/sessions/" + sessionId + "#session-exercise-" + exerciseId;
    }
}
