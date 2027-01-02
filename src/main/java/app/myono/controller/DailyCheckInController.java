package app.myono.controller;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.myono.dto.DailyCheckInForm;
import app.myono.security.CurrentUserProvider;
import app.myono.service.DailyCheckInService;
import app.myono.util.RateLimiter;
import jakarta.validation.Valid;

/** HTTP boundary for the athlete's daily check-up. Identity and date never come from HTTP. */
@Controller
public class DailyCheckInController {

    private static final String INVALID_MESSAGE_KEY = "checkin.error.invalid";
    private static final String TOO_FAST_MESSAGE_KEY = "checkin.error.tooFast";

    private final DailyCheckInService checkIns;
    private final CurrentUserProvider currentUser;
    private final RateLimiter rateLimiter;
    private final long checkInsPerHour;
    /** L'anello toglie la fatica e il sonno del check-up (29/10): salvato uno, si ricalcola subito. */
    private final app.myono.service.DashboardService dashboard;

    /** La carta di benvenuto della home (07/11): un check-up fatto la spegne. Null nelle prove che non la guardano. */
    private app.myono.service.Welcome welcome;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setWelcome(app.myono.service.Welcome welcome) {
        this.welcome = welcome;
    }

    /**
     * @param checkInsPerHour how many check-ups one athlete may post in an hour. The audit of
     *     September 2026 (C-1) found this controller had no limiter at all while every save could
     *     start a billed model call: the free-text box is read for notes, and a loop over this
     *     endpoint was a loop over the provider. Twelve an hour is one every five minutes, which is
     *     far more than anyone corrects a form and far less than a loop
     */
    public DailyCheckInController(
            DailyCheckInService checkIns,
            CurrentUserProvider currentUser,
            RateLimiter rateLimiter,
            @Value("${app.ratelimit.check-ins-per-hour:12}") long checkInsPerHour,
            app.myono.service.DashboardService dashboard) {
        this.dashboard = dashboard;
        this.checkIns = checkIns;
        this.currentUser = currentUser;
        this.rateLimiter = rateLimiter;
        this.checkInsPerHour = checkInsPerHour;
    }

    /**
     * Dedicated page for reading or editing today's check-up.
     *
     * <p>Il foglio arriva aperto anche dopo un salvataggio rifiutato ({@code checkInErrorKey} nel
     * flash): il rifiuto rimanda qui senza {@code compila}, all'ancora della frase
     * ({@code #checkin-errore}), e l'errore sta dentro al foglio. Con lo script lo riapriva
     * {@code data-open-on-error}; senza, chi aveva appena premuto «Salva» non vedeva né l'errore né i
     * valori scritti (verifiche del 26/09). Il foglio delle gare fa gia' cosi'.
     *
     * @param compila chiesto dalle due porte della home e da «Inizia il check-up» di questa pagina
     *     ({@code ?compila=true}): la pagina manda il foglio gia' aperto. Con lo script le porte
     *     aprono il foglio dove stanno e qui non ci si arriva; senza, un {@code <dialog>} non si apre
     *     da un bottone, e questo e' il modo in cui le porte fanno qualcosa lo stesso - il foglio
     *     aperto dal server e' un pannello nel flusso sotto la carta ({@code checkin.css},
     *     {@code scripting: none}), e con lo script {@code app.js} lo riapre modale
     *     ({@code data-sheet-autoopen}), come il foglio delle gare. Un sì o un no: nient'altro dalla
     *     richiesta arriva alla pagina
     */
    @GetMapping("/check-up")
    public String page(
            @RequestParam(name = "range", defaultValue = "30") String requestedRange,
            @RequestParam(name = "compila", defaultValue = "false") boolean compila,
            Model model, jakarta.servlet.http.HttpSession session) {
        var userId = currentUser.get().id();
        var today = checkIns.today(userId).orElse(null);
        model.addAttribute("dailyCheckIn", today);
        // «Come stai oggi?» (03/11): i giri di oggi, in cima al foglio.
        model.addAttribute("checkUpThread", CheckUpTalkController.turnsOf(session, userId, checkIns.day(userId)));
        model.addAttribute("checkInHistory", checkIns.history(userId, historyRange(requestedRange)));
        model.addAttribute("standaloneCheckUp", true);
        // Il flash e' gia' nel modello quando l'handler parte: un salvataggio rifiutato torna aperto.
        model.addAttribute("checkInSheetOpen", compila || model.containsAttribute("checkInErrorKey")
                || model.containsAttribute("sayErrorKey"));
        if (!model.containsAttribute("checkInForm")) {
            model.addAttribute(
                    "checkInForm",
                    today == null ? new DailyCheckInForm() : DailyCheckInForm.from(today));
        }
        return "check-up/index";
    }

    /**
     * Saves from the dedicated page and keeps the athlete on that page.
     *
     * <p>A refusal lands on its sentence ({@code #checkin-errore}): without the script the sheet comes
     * back open as a panel in the flow, and the sentence was 736 points down an 800-point screen, under
     * the bottom bar (taglio 7, D10, 26/09).
     */
    @PostMapping("/check-up")
    public String saveFromCheckUpPage(
            @Valid @ModelAttribute("checkInForm") DailyCheckInForm form,
            BindingResult validation,
            RedirectAttributes redirect,
            jakarta.servlet.http.HttpSession session,
            @RequestParam(name = "nonInviate", required = false) String nonInviate) {
        return save(form, validation, redirect, session, nonInviate, "redirect:/check-up", "redirect:/check-up#checkin-errore");
    }

    /**
     * Salva il foglio aperto da una delle due porte della home, e torna sulla home, dove a check-up
     * fatto le porte spariscono.
     */
    @PostMapping("/check-in")
    public String saveFromDashboard(
            @Valid @ModelAttribute("checkInForm") DailyCheckInForm form,
            BindingResult validation,
            RedirectAttributes redirect,
            jakarta.servlet.http.HttpSession session,
            @RequestParam(name = "nonInviate", required = false) String nonInviate) {
        // Senza ancora: sulla home il foglio lo riapre data-open-on-error, e la frase e' dentro.
        return save(form, validation, redirect, session, nonInviate, "redirect:/dashboard", "redirect:/dashboard");
    }

    private String save(
            DailyCheckInForm form,
            BindingResult validation,
            RedirectAttributes redirect,
            jakarta.servlet.http.HttpSession session,
            String nonInviate,
            String destination,
            String refusedTo) {
        String left = CheckUpTalkController.wordsOf(nonInviate);
        if (validation.hasErrors()) {
            carryValidationFailure(form, redirect);
            if (!left.isEmpty()) {
                redirect.addFlashAttribute("sayDraft", left);
            }
            return refusedTo;
        }

        var userId = currentUser.get().id();
        // Before the save, because the save is what may call the model: a limiter after it would
        // bound the redirect and not the bill. Per athlete, like the upload limiter it copies.
        if (!rateLimiter.tryConsumeFor(userId, "check-in", checkInsPerHour, Duration.ofHours(1))) {
            redirect.addFlashAttribute("checkInForm", form);
            redirect.addFlashAttribute("checkInErrorKey", TOO_FAST_MESSAGE_KEY);
            return refusedTo;
        }

        // Le parole sono quelle di «Come stai oggi?» che aspettavano il check-up (03/11), mai un campo del modulo: «Tue
        // considerazioni» non c'e' piu', e un «feedback» scritto a mano nella richiesta non scrive niente. Senza parole
        // in attesa, quelle di oggi restano come sono (DailyCheckInService.saveToday).
        java.time.LocalDate day = checkIns.day(userId);
        String held = CheckUpTalkController.heldWords(session, userId, day);
        // Words left in the box without the arrow go with the save (02/01, «Ho la febbre» written there and lost).
        if (!left.isEmpty()) {
            held = DailyCheckInService.joined(held, left);
        }
        form.setFeedback(held == null ? null : DailyCheckInService.joined(
                checkIns.today(userId).map(app.myono.dto.DailyCheckInView::feedback).orElse(null), held));
        try {
            checkIns.saveToday(userId, form);
            CheckUpTalkController.wordsSaved(session, userId, day);
            dashboard.invalidate(userId);
            redirect.addFlashAttribute("checkUpSaved", true);
            if (welcome != null) {
                welcome.done(userId);
            }
        } catch (IllegalArgumentException invalid) {
            // Fail closed for tampered values without reflecting the submitted value into a log.
            carryValidationFailure(form, redirect);
            return refusedTo;
        }
        return destination;
    }

    private static int historyRange(String requestedRange) {
        if ("7".equals(requestedRange)) {
            return 7;
        }
        if ("90".equals(requestedRange)) {
            return 90;
        }
        return 30;
    }

    private static void carryValidationFailure(
            DailyCheckInForm form,
            RedirectAttributes redirect) {
        redirect.addFlashAttribute("checkInForm", form);
        redirect.addFlashAttribute("checkInErrorKey", INVALID_MESSAGE_KEY);
    }
}
