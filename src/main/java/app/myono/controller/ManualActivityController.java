package app.myono.controller;

import app.myono.dto.ManualActivityForm;
import app.myono.security.CurrentUserProvider;
import app.myono.service.ManualActivityService;
import java.util.List;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Writing down a session nothing recorded.
 *
 * <p>One endpoint, because the form itself needs none: it is a bottom sheet drawn with the page that
 * holds it - the week card on the home, and the history ({@code fragments/manual-activity}) - so
 * there is no page to fetch and nothing to render before the athlete has typed anything.
 *
 * <p>Back where it was written afterwards, with the figures the session came to. The home is the
 * default: the entry changes the strip above the button - the day gets its tick, the weekly targets
 * move - so the page they return to is the answer to what they did. From the history the sheet says
 * so ({@code back=/sessions}), and the new row at the top of the list is the answer there. Until
 * 26/09 every entry went to the home, and a refusal lost what had been typed: from the history, a
 * walk of 5 km without a duration came back on the home as «Corsa, 0 km» (cut 5, D1).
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
     *
     * <p>A refusal goes back with the sentence and with the form as it arrived ({@code manualTyped}),
     * so the sheet opens again as it was written - the discipline, the day, both wheels, the hours, minutes and seconds,
     * the muscle groups, the words - cut to what the sheet can show ({@link ManualActivityForm#forTheFlash}):
     * the flash lives in the session, and it carried whatever the request carried.
     *
     * @param back the page the sheet was on, from an allow-list ({@link #returnTo})
     */
    @PostMapping("/activities/manual")
    public String record(
            @RequestParam(required = false) String sport,
            @RequestParam(required = false) String distanceKm,
            @RequestParam(required = false) String distanceM,
            @RequestParam(required = false) String durationH,
            @RequestParam(required = false) String durationMin,
            @RequestParam(required = false) String durationSec,
            @RequestParam(required = false) List<String> areas,
            @RequestParam(required = false) String description,
            @RequestParam(required = false) String when,
            @RequestParam(required = false) String day,
            @RequestParam(required = false) String back,
            RedirectAttributes redirect) {

        ManualActivityForm form = new ManualActivityForm(sport, distanceKm, distanceM, durationH,
                durationMin, durationSec, areas, description, when, day);
        ManualActivityService.Recorded recorded = manual.record(currentUser.get().id(), form);

        if (!recorded.isSaved()) {
            redirect.addFlashAttribute("manualError", recorded.errorKey());
            redirect.addFlashAttribute("manualTyped", form.forTheFlash());
            return "redirect:" + returnTo(back);
        }
        // What the session came to, handed straight back rather than read out of the row that was
        // just written: the athlete asked the box to answer with the average speed and the energy
        // cost, and an answer that needs another query is an answer that can disagree with itself.
        redirect.addFlashAttribute("manualSaved", recorded.effort());
        // In che settimana e' andato (15/11): la domenica scritta il lunedi' non «conta nella tua settimana».
        if (recorded.lastWeek()) {
            redirect.addFlashAttribute("manualLastWeek", true);
        }
        // E la seduta in programma che ha chiuso, se ne ha chiusa una: «Ieri c'era «Corsa» in programma: è segnata fatta».
        if (recorded.ticked() != null) {
            redirect.addFlashAttribute("manualTicked", recorded.ticked());
        }
        return "redirect:" + returnTo(back);
    }

    /**
     * Where the sheet was: the history when it says so, the home otherwise - on the home, «Attività recenti»,
     * where the sheet's command and the box with what the session came to have stood since 06/10. Before, the
     * home was its top, and the box was a scroll away from the athlete who had just saved.
     *
     * <p>An allow-list and not the parameter itself, like {@code ActivityController}'s: a redirect to
     * whatever the request asked for is an open redirect, and {@code back=//elsewhere} would bounce
     * the athlete off this site with their session still warm.
     */
    private static String returnTo(String back) {
        return "/sessions".equals(back) ? "/sessions" : HOME_RECENT;
    }

    /** «Attività recenti» on the home: the section {@code dashboard/index.html} puts the manual sheet in. */
    static final String HOME_RECENT = "/dashboard#sezione-allenamenti";
}
