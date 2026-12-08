package app.myono.controller;

import app.myono.dto.ManualActivityForm;
import app.myono.dto.TrainingPlanView;
import app.myono.model.SportType;
import app.myono.security.CurrentUserProvider;
import app.myono.service.ManualActivityService;
import app.myono.service.TrainingPlanService;
import app.myono.service.WorkoutSessionService;
import jakarta.servlet.http.HttpSession;
import java.io.Serializable;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Writing down a session nothing recorded.
 *
 * <p>One endpoint for the form itself, which needs nothing else: it is a bottom sheet drawn with the page that
 * holds it - the week card on the home, and the history ({@code fragments/manual-activity}) - so
 * there is no page to fetch and nothing to render before the athlete has typed anything. <b>Since 08/12 the gym asks
 * for the card that was done</b> (Luca: <i>«Registra allenamento fa schifo per palestra [...] deve far scegliere la
 * scheda fatta, se non presente scheda mettere comando "carica la scheda che hai fatto"»</i>): the athlete's cards
 * arrive in the sheet only when the gym is chosen ({@link #cards}), because a library is a list without a bound and
 * the home draws the sheet on every visit; and «Carica la scheda che hai fatto» goes to the card's creation and back
 * ({@link #loadACard}, {@link #backAfterACard}).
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
    private final CurrentAthlete athlete;
    private final TrainingPlanService plans;
    private final WorkoutSessionService workouts;

    public ManualActivityController(ManualActivityService manual, CurrentUserProvider currentUser,
            CurrentAthlete athlete, TrainingPlanService plans, WorkoutSessionService workouts) {
        this.manual = manual;
        this.currentUser = currentUser;
        this.athlete = athlete;
        this.plans = plans;
        this.workouts = workouts;
    }

    /**
     * The athlete's gym cards, for «Quale scheda hai fatto?» in the sheet: the same rows as «Scegli la scheda»
     * ({@link StartChoice}), with its filter, mine then Myono's then imported, and when each was last done. Asked by the
     * sheet when the gym is chosen, not drawn with the page. A card with no exercises is left out: there is nothing to
     * record from it.
     *
     * @param scelta the card already chosen - a refused sheet, or the card just loaded - which comes back ticked
     */
    @GetMapping("/activities/manual/schede")
    public String cards(@RequestParam(name = "scelta", required = false) String scelta,
            @RequestParam(required = false) String back, Model model) {
        UUID userId = currentUser.get().id();
        // Una scheda senza esercizi non si registra (WorkoutSessionService.recordDone la rifiuta): non si offre, e con
        // solo quelle il foglio dice che una scheda non c'e'.
        List<TrainingPlanView> filled = plans.library(userId).stream()
                .filter(plan -> plan.sport() == SportType.STRENGTH && !plan.isEmpty()).toList();
        StartChoice choice = StartChoice.of(filled, workouts.lastDoneByPlan(userId), athlete.now(), null,
                SportType.STRENGTH.id());
        model.addAttribute("manualCards", choice.disciplines().stream()
                .filter(discipline -> discipline.sport() == SportType.STRENGTH).findFirst().orElse(null));
        model.addAttribute("manualChosen", new ManualActivityForm(SportType.STRENGTH.name(), null, null, null, null, null,
                null, null, null, null, scelta));
        model.addAttribute("manualBack", "/sessions".equals(back) ? "/sessions" : "/dashboard");
        return "fragments/manual-activity :: cards";
    }

    /**
     * «Scrivila a mano» and «Importala da una foto» under «Carica la scheda che hai fatto»: the card's creation, as
     * «Scegli la scheda» opens it, remembering in the session where the sheet was. When the card is created
     * ({@code TrainingPlanController.createStarted}) the athlete comes back to the sheet with it chosen
     * ({@link #backAfterACard}). Remembered for {@link #A_CARD_TAKES} at most: a creation left halfway must not turn a
     * card made next week into a trip to the sheet.
     *
     * @param strada {@code foto} for the photo, anything else to write it
     */
    @GetMapping("/activities/manual/carica")
    public String loadACard(@RequestParam(required = false) String strada, @RequestParam(required = false) String back,
            HttpSession session) {
        session.setAttribute(LOADING_A_CARD, new LoadingACard(returnTo(back), Instant.now()));
        return "foto".equals(strada) ? "redirect:/plans/new?sport=" + SportType.STRENGTH.id() + "&strada=foto#foto"
                : "redirect:/plans/new?sport=" + SportType.STRENGTH.id();
    }

    /**
     * Back to the sheet with the card just created, if the athlete left the sheet to load it ({@link #loadACard}) and
     * not longer ago than {@link #A_CARD_TAKES}: the sheet opens with the gym and this card chosen. Once only.
     *
     * @return where to go, or empty when the card was not made from the sheet
     */
    static Optional<String> backAfterACard(HttpSession session, UUID planId, RedirectAttributes redirect) {
        Object stored = session.getAttribute(LOADING_A_CARD);
        if (!(stored instanceof LoadingACard loading)) {
            return Optional.empty();
        }
        session.removeAttribute(LOADING_A_CARD);
        if (loading.since().isBefore(Instant.now().minus(A_CARD_TAKES))) {
            return Optional.empty();
        }
        redirect.addFlashAttribute("manualTyped", new ManualActivityForm(SportType.STRENGTH.name(), null, null, null,
                null, null, null, null, null, null, planId.toString()));
        redirect.addFlashAttribute("savedKey", "saved.plan");
        String page = loading.back().startsWith("/sessions") ? "/sessions" : "/dashboard";
        return Optional.of(page + "?inserisci#manual-sheet");
    }

    /**
     * The card was made another way - several at once from Myono, into the calendar, from the welcome - and none of those
     * goes back to the sheet: what {@link #loadACard} remembered is forgotten, or the next card written within half an hour
     * would land on the sheet instead of its own page.
     */
    static void forgetTheSheet(HttpSession session) {
        session.removeAttribute(LOADING_A_CARD);
    }

    /** How long a card's creation started from the sheet brings the athlete back to it. */
    static final Duration A_CARD_TAKES = Duration.ofMinutes(30);

    /** The session attribute of {@link #loadACard}. */
    static final String LOADING_A_CARD = "manualLoadingACard";

    /** Where the sheet was, and when the athlete left it to load a card. In the session, so it can be serialised. */
    record LoadingACard(String back, Instant since) implements Serializable {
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
     * the card, the words - cut to what the sheet can show ({@link ManualActivityForm#forTheFlash}):
     * the flash lives in the session, and it carried whatever the request carried.
     *
     * @param planId the gym card that was done (since 08/12; the muscle groups the sheet asked until then are gone)
     * @param back   the page the sheet was on, from an allow-list ({@link #returnTo})
     */
    @PostMapping("/activities/manual")
    public String record(
            @RequestParam(required = false) String sport,
            @RequestParam(required = false) String distanceKm,
            @RequestParam(required = false) String distanceM,
            @RequestParam(required = false) String durationH,
            @RequestParam(required = false) String durationMin,
            @RequestParam(required = false) String durationSec,
            @RequestParam(required = false) String description,
            @RequestParam(required = false) String when,
            @RequestParam(required = false) String day,
            @RequestParam(required = false) String planId,
            @RequestParam(required = false) String back,
            RedirectAttributes redirect) {

        ManualActivityForm form = new ManualActivityForm(sport, distanceKm, distanceM, durationH,
                durationMin, durationSec, null, description, when, day, planId);
        ManualActivityService.Recorded recorded = manual.recordFromTheSheet(currentUser.get().id(), form);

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
