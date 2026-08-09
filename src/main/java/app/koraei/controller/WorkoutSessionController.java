package app.koraei.controller;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.koraei.dto.GymCoachReply;
import app.koraei.security.CurrentUserProvider;
import app.koraei.service.TrainingHistoryService;
import app.koraei.service.WorkoutSessionService;

/**
 * The Tracker: a workout in progress, and its finished recap.
 *
 * <p>Every action answers twice. A plain form post replies with a redirect; a request from HTMX
 * gets the tracker fragment alone, swapped in place. That difference is the whole feature here:
 * this page is open on a phone mid-set, and a full reload after every tick sent the athlete back
 * to the top of the workout to find their place again. Without JavaScript the redirect still
 * works, every button included — which matters in a gym, on whatever connection the gym has.
 *
 * <p>No method takes a user id from the request; it always comes from the security context, and
 * {@link WorkoutSessionService} reaches exercise logs and set logs only through the caller's own
 * session (spec §7.6).
 *
 * <p>The model attribute is called {@code workout}, not {@code session}. Thymeleaf reserves
 * {@code session}, {@code param} and {@code application} for the servlet's own context objects, and
 * a model attribute by one of those names is silently shadowed: {@code ${session}} resolves to the
 * HTTP session's attribute map, so the page fails at render time with "method not found on
 * SessionAttributeMap" — a 500 on the very page "Esegui Scheda" redirects to.
 * {@code ReservedTemplateVariableTest} fails the build if the name comes back.
 */
@Controller
public class WorkoutSessionController {

    /** The fragment every in-place action answers with. */
    private static final String TRACKER = "fragments/workout-tracker :: tracker";

    private final WorkoutSessionService sessions;
    private final TrainingHistoryService history;
    private final CurrentUserProvider currentUser;

    public WorkoutSessionController(WorkoutSessionService sessions, TrainingHistoryService history,
            CurrentUserProvider currentUser) {
        this.sessions = sessions;
        this.history = history;
        this.currentUser = currentUser;
    }

    /**
     * The history: every workout, newest first.
     *
     * <p>Until this existed the notes an athlete wrote mid-workout, and the coach's closing
     * analysis, were reachable only from the redirect that followed "Termina Allenamento". Nothing
     * linked to {@code /sessions/{id}} and there was no list, so leaving that page lost the URL —
     * stored, never shown again. This is where they live now.
     *
     * <p>And it is every workout, not only the gym ones. This page listed {@code workout_sessions}
     * and nothing else, so an athlete who had run five times that week opened their history, saw
     * three barbell sessions and reasonably concluded the runs had not been recorded. They had
     * been; they were on a page the menu did not link to. {@link TrainingHistoryService} now
     * returns both kinds in one chronological list.
     */
    @GetMapping("/sessions")
    public String history(@RequestParam(defaultValue = "0") int page, Model model) {
        addHistory(model, page);
        return "session/list";
    }

    /**
     * Deletes one logged workout, with everything logged under it.
     *
     * <p>Answers twice like every other action here: the list alone for HTMX, swapped where the
     * athlete is standing, and a redirect for a plain form post.
     *
     * <p>The page number travels with the request so the athlete stays on the page they were
     * reading. Deleting the last row of page 3 can leave page 3 empty, which is honest — the pager
     * still offers "newer", and inventing a jump to another page would move them somewhere they did
     * not ask to be.
     */
    @PostMapping("/sessions/{sessionId}/delete")
    public String delete(@PathVariable UUID sessionId,
            @RequestParam(defaultValue = "0") int page,
            @RequestHeader(value = "HX-Request", required = false) String htmx,
            Model model) {

        sessions.delete(currentUser.get().id(), sessionId);
        if (htmx != null) {
            addHistory(model, page);
            return "fragments/workout-history :: historyList";
        }
        return "redirect:/sessions" + (page > 0 ? "?page=" + page : "");
    }

    /** One page of the history, for the page and for the fragment alike. */
    private void addHistory(Model model, int page) {
        UUID userId = currentUser.get().id();
        int wanted = Math.max(page, 0);
        model.addAttribute("workouts", history.page(userId, wanted));
        model.addAttribute("page", wanted);
        model.addAttribute("total", history.count(userId));
        model.addAttribute("pageSize", TrainingHistoryService.PAGE_SIZE);
    }

    @GetMapping("/sessions/{sessionId}")
    public String open(@PathVariable UUID sessionId, Model model) {
        return sessions.find(currentUser.get().id(), sessionId)
                .map(workout -> {
                    model.addAttribute("workout", workout);
                    return "session/index";
                })
                .orElse("redirect:/plans");
    }

    @PostMapping("/sessions/{sessionId}/exercises/{exerciseId}/sets/{setId}/update")
    public String updateSet(@PathVariable UUID sessionId, @PathVariable UUID exerciseId,
            @PathVariable UUID setId,
            @RequestParam(required = false) String reps,
            @RequestParam(required = false) BigDecimal weightKg,
            @RequestParam(required = false) Short restSeconds,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model) {
        sessions.updateSet(currentUser.get().id(), sessionId, exerciseId, setId, reps, weightKg, restSeconds);
        return answer(sessionId, exerciseId, null, htmx, model);
    }

    /**
     * The check-off, mid-workout.
     *
     * <p>A POST rather than a GET even though it is one boolean: it changes stored state, and a
     * link that a browser or a scanner may follow on its own must never do that.
     */
    @PostMapping("/sessions/{sessionId}/exercises/{exerciseId}/sets/{setId}/toggle")
    public String toggleSet(@PathVariable UUID sessionId, @PathVariable UUID exerciseId,
            @PathVariable UUID setId,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model) {
        sessions.toggleSet(currentUser.get().id(), sessionId, exerciseId, setId);
        return answer(sessionId, exerciseId, null, htmx, model);
    }

    @PostMapping("/sessions/{sessionId}/exercises/{exerciseId}/note")
    public String updateNote(@PathVariable UUID sessionId, @PathVariable UUID exerciseId,
            @RequestParam(required = false) String note,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model) {
        sessions.updateExerciseNote(currentUser.get().id(), sessionId, exerciseId, note);
        return answer(sessionId, exerciseId, null, htmx, model);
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
            @RequestHeader(value = "HX-Request", required = false) String htmx,
            Model model, RedirectAttributes redirect) {
        Optional<GymCoachReply> reply = sessions.requestExerciseFeedback(
                currentUser.get().id(), sessionId, exerciseId);
        return answer(sessionId, exerciseId, refusal(reply, htmx, redirect), htmx, model);
    }

    @PostMapping("/sessions/{sessionId}/notes")
    public String updateSessionNote(@PathVariable UUID sessionId,
            @RequestParam(required = false) String notes,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model) {
        sessions.updateSessionNote(currentUser.get().id(), sessionId, notes);
        return answer(sessionId, null, null, htmx, model);
    }

    /**
     * Corrects when the session happened.
     *
     * <p>The date and time arrive as a wall clock from an {@code <input type="datetime-local">} and
     * are read in the athlete's own zone by the service: "venerdì 18:30" is a different instant in
     * Rome and in Denver, and only the athlete's zone makes it the one they meant.
     *
     * <p>A moment in the future, or further back than the service allows, is refused rather than
     * clamped, and the athlete is told - storing a date nobody chose in the field every other figure
     * is computed from would be worse than the mistake being corrected.
     */
    @PostMapping("/sessions/{sessionId}/when")
    public String moveSession(@PathVariable UUID sessionId,
            @RequestParam(name = "when", required = false)
            @org.springframework.format.annotation.DateTimeFormat(iso =
                    org.springframework.format.annotation.DateTimeFormat.ISO.DATE_TIME)
            java.time.LocalDateTime when,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model) {

        boolean moved = sessions.moveTo(currentUser.get().id(), sessionId, when);
        return answer(sessionId, null, moved ? null : "session.when.refused", htmx, model);
    }

    /** "Termina Allenamento": closes the workout and asks the coach for one closing analysis. */
    @PostMapping("/sessions/{sessionId}/finish")
    public String finish(@PathVariable UUID sessionId, @RequestParam(required = false) String notes,
            @RequestHeader(value = "HX-Request", required = false) String htmx,
            Model model, RedirectAttributes redirect) {
        Optional<GymCoachReply> reply = sessions.finish(currentUser.get().id(), sessionId, notes);
        return answer(sessionId, null, refusal(reply, htmx, redirect), htmx, model);
    }

    /**
     * Surfaces why the coach did not answer.
     *
     * <p>A refusal is not an error the athlete caused — a busy provider or a reached cap — so it is
     * shown once as a plain notice rather than silently leaving the "ask the coach" button in place
     * with no explanation.
     *
     * @return the message key for the swapped fragment; null when there is nothing to say, or when
     *         the answer is a redirect and the key has been put in the flash instead
     */
    private String refusal(Optional<GymCoachReply> reply, String htmx, RedirectAttributes redirect) {
        String key = reply.filter(r -> !r.isAnswered()).map(GymCoachReply::messageKey).orElse(null);
        if (key != null && htmx == null) {
            // Survives the redirect, and lands in the model under the same name the fragment
            // reads - so the template has one expression, not two.
            redirect.addFlashAttribute("gymError", key);
            return null;
        }
        return key;
    }

    /**
     * The tracker in place for HTMX, a redirect for everyone else.
     *
     * @param exerciseId the exercise just worked on, so the redirect lands there rather than at the
     *                   top of a long workout; null when the action was not about one
     * @param errorKey   i18n key to show above the tracker, or null
     * @param htmx       set by HTMX on requests it makes; absent for a plain form post
     */
    private String answer(UUID sessionId, UUID exerciseId, String errorKey, String htmx, Model model) {
        if (htmx != null) {
            // A session that is not the caller's has no fragment to render. Ask the browser for
            // the library rather than swapping in an empty tracker.
            return sessions.find(currentUser.get().id(), sessionId).map(workout -> {
                model.addAttribute("workout", workout);
                model.addAttribute("gymError", errorKey);
                return TRACKER;
            }).orElse("redirect:/plans");
        }
        String anchor = exerciseId == null ? "" : "#session-exercise-" + exerciseId;
        return "redirect:/sessions/" + sessionId + anchor;
    }
}
