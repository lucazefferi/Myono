package app.hybrx.controller;

import java.util.UUID;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;

import app.hybrx.dto.WorkoutRating;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.WorkoutEffectivenessService;

/**
 * The grade on the last-session card, fetched by the card once the page has painted.
 *
 * <p>A POST, like every other route that can spend a completion. A GET here would let a browser's
 * link prefetcher, a crawler or a mistyped anchor grade a workout at the athlete's expense.
 *
 * <p>The workout is named in the path, and the service resolves it by id <em>and</em> user — so an id
 * belonging to somebody else resolves to nothing, which is the same answer as an id that does not
 * exist. Nothing here needs to know the difference.
 *
 * <p>Idempotent by construction: a workout that already carries a grade returns it without asking
 * the coach anything, so a repeated request, a double tap or a retried swap costs one call in total.
 */
@Controller
public class WorkoutEffectivenessController {

    private final WorkoutEffectivenessService effectiveness;
    private final CurrentUserProvider currentUser;

    public WorkoutEffectivenessController(WorkoutEffectivenessService effectiveness,
            CurrentUserProvider currentUser) {
        this.effectiveness = effectiveness;
        this.currentUser = currentUser;
    }

    @PostMapping("/dashboard/effectiveness/{activityId}")
    public String grade(@PathVariable UUID activityId, Model model) {
        UUID userId = currentUser.get().id();

        // A coach who could not answer leaves a tile that says so, not no tile. The swap replaces
        // the waiting tile, and an empty reply took the fourth square off the gym card, whose rule
        // is four tiles in four fixed places (scan S-066). The next visit to the dashboard offers to
        // ask again - right for a provider hiccup, free when the reason was the daily allowance.
        model.addAttribute("rating",
                WorkoutRating.of(effectiveness.grade(userId, activityId)));
        model.addAttribute("ratingActivityId", activityId);
        model.addAttribute("ratingAsked", true);
        return "fragments/effectiveness :: tile";
    }
}
