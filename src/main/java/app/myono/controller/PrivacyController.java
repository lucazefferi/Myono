package app.myono.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.security.PasswordAttempts;
import app.myono.security.SessionTerminator;
import app.myono.service.AthletePlans;
import app.myono.service.GdprService;

/** Account-data controls that remain available in the product. */
@Controller
public class PrivacyController {

    private final GdprService gdpr;
    /** Il piano in vigore di chi guarda, per la carta dell'abbonamento. */
    private final AthletePlans plans;
    private final CurrentUserProvider currentUserProvider;
    private final SessionTerminator sessionTerminator;
    /** A limit on typing the password again: see {@link PasswordAttempts}. */
    private final PasswordAttempts passwordAttempts;

    public PrivacyController(
            GdprService gdpr,
            AthletePlans plans,
            CurrentUserProvider currentUserProvider,
            SessionTerminator sessionTerminator,
            PasswordAttempts passwordAttempts) {
        this.gdpr = gdpr;
        this.plans = plans;
        this.passwordAttempts = passwordAttempts;
        this.currentUserProvider = currentUserProvider;
        this.sessionTerminator = sessionTerminator;
    }

    /**
     * The page, the mock's 28 (taglio 9, 27/09), and its one sheet: «Elimina l'account», which the server
     * sends open for {@code ?elimina} - the row is a link, so without a script the sheet is reached too - and
     * for a refusal, which comes back to it with its sentence.
     *
     * <p>And the plan of whoever is looking (T9-D10, Luca, 27/09: «Carta abbonamento deve dire che abbonamento sei»):
     * since 22/11 the plan in force ({@link AthletePlans}), so a trial says «Prova Premium» with the day it ends, and an
     * admin without limits «Senza limiti». The subscription card says it with the word of its value. Nothing else about
     * subscriptions is there, because nothing else exists (payments are placeholders). Reading it is also what starts
     * the trial of an account just activated, if nothing else has read the plan before.
     */
    @GetMapping("/privacy")
    public String privacyPage(@RequestParam java.util.Map<String, String> asked, org.springframework.ui.Model model) {
        boolean open = asked.containsKey("elimina") || model.getAttribute("errorKey") != null;
        model.addAttribute("openSheet", open ? "elimina" : null);
        AthletePlans.InForce plan = plans.inForce(currentUserProvider.get().id());
        model.addAttribute("plan", plan.plan());
        model.addAttribute("trialEndsAt", plan.trialEndsAt());
        return "user/privacy";
    }

    /** A refusal goes back to the sheet that sent it, open, with the sentence in view (taglio 9, 27/09). */
    static final String BACK_TO_THE_SHEET = "redirect:/privacy?elimina=true#elimina";

    /**
     * Deletes the account after confirming the password.
     *
     * <p>The session is invalidated explicitly: leaving a signed-in session pointing at a user
     * that no longer exists would produce confusing failures on the next request. And the browser
     * is told to forget the account, as on logout: the two cookies and the site's storage.
     */
    @PostMapping("/privacy/delete-account")
    public String deleteAccount(
            @RequestParam String password,
            HttpServletRequest request,
            HttpServletResponse response,
            RedirectAttributes redirectAttributes) {

        CurrentUser user = currentUserProvider.get();

        if (!passwordAttempts.allow(user.id())) {
            redirectAttributes.addFlashAttribute("errorKey", "password.tooManyAttempts");
            return BACK_TO_THE_SHEET;
        }
        // DELETED and ALREADY_GONE end the same way: the second request of a double tap lands where the
        // first did, on «Il tuo account e tutti i dati sono stati eliminati» (taglio 9, D8).
        if (gdpr.deleteAccount(user.id(), password) == GdprService.Deletion.WRONG_PASSWORD) {
            redirectAttributes.addFlashAttribute("errorKey", "privacy.delete.wrongPassword");
            return BACK_TO_THE_SHEET;
        }

        sessionTerminator.endSession(request, response);
        return "redirect:/login?deleted";
    }
}
