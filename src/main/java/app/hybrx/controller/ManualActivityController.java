package app.hybrx.controller;

import app.hybrx.dto.ManualActivityForm;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.ManualActivityService;
import java.util.List;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Writing down a session nothing recorded.
 *
 * <p>One endpoint, because the form itself needs none: it is a {@code <details>} on the dashboard
 * that opens in place, so there is no page to fetch and nothing to render before the athlete has
 * typed anything.
 *
 * <p>Straight back to the dashboard afterwards, with one line saying what happened. The entry the
 * athlete just made changes the strip above the button — the day gets its tick, the weekly targets
 * move — so the page they return to is the answer to what they did.
 */
@Controller
public class ManualActivityController {

    private final ManualActivityService manual;
    private final CurrentUserProvider currentUser;

    public ManualActivityController(ManualActivityService manual, CurrentUserProvider currentUser) {
        this.manual = manual;
        this.currentUser = currentUser;
    }

    /**
     * Records one session and says so.
     *
     * <p>Every field arrives as a request parameter rather than a bound object: they are all strings
     * the service parses, and a binding failure on a number the athlete typed would be an error page
     * instead of the sentence telling them what to fix.
     */
    @PostMapping("/activities/manual")
    public String record(
            @RequestParam(required = false) String sport,
            @RequestParam(required = false) String distanceKm,
            @RequestParam(required = false) String distanceM,
            @RequestParam(required = false) String durationH,
            @RequestParam(required = false) String durationMin,
            @RequestParam(required = false) List<String> areas,
            @RequestParam(required = false) String description,
            RedirectAttributes redirect) {

        ManualActivityService.Recorded recorded = manual.record(currentUser.get().id(),
                new ManualActivityForm(sport, distanceKm, distanceM, durationH, durationMin,
                        areas, description));

        if (!recorded.isSaved()) {
            redirect.addFlashAttribute("manualError", recorded.errorKey());
            return "redirect:/dashboard";
        }
        // What the session came to, handed straight back rather than read out of the row that was
        // just written: the athlete asked the box to answer with the average speed and the energy
        // cost, and an answer that needs another query is an answer that can disagree with itself.
        redirect.addFlashAttribute("manualSaved", recorded.effort());
        return "redirect:/dashboard";
    }
}
