package app.hybrx.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.security.PasswordAttempts;
import app.hybrx.security.SessionTerminator;
import app.hybrx.service.GdprService;

/** Account-data controls that remain available in the product. */
@Controller
public class PrivacyController {

    private final GdprService gdpr;
    private final CurrentUserProvider currentUserProvider;
    private final SessionTerminator sessionTerminator;
    /** A limit on typing the password again: see {@link PasswordAttempts}. */
    private final PasswordAttempts passwordAttempts;

    public PrivacyController(
            GdprService gdpr,
            CurrentUserProvider currentUserProvider,
            SessionTerminator sessionTerminator,
            PasswordAttempts passwordAttempts) {
        this.gdpr = gdpr;
        this.passwordAttempts = passwordAttempts;
        this.currentUserProvider = currentUserProvider;
        this.sessionTerminator = sessionTerminator;
    }

    /**
     * The page, the mock's 28 (taglio 9, 27/09), and its one sheet: «Elimina l'account», which the server
     * sends open for {@code ?elimina} - the row is a link, so without a script the sheet is reached too - and
     * for a refusal, which comes back to it with its sentence.
     */
    @GetMapping("/privacy")
    public String privacyPage(@RequestParam java.util.Map<String, String> asked, org.springframework.ui.Model model) {
        boolean open = asked.containsKey("elimina") || model.getAttribute("errorKey") != null;
        model.addAttribute("openSheet", open ? "elimina" : null);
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
