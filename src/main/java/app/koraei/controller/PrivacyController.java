package app.koraei.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.koraei.security.CurrentUser;
import app.koraei.security.CurrentUserProvider;
import app.koraei.security.SessionTerminator;
import app.koraei.service.GdprService;

/** Account-data controls that remain available in the product. */
@Controller
public class PrivacyController {

    private final GdprService gdpr;
    private final CurrentUserProvider currentUserProvider;
    private final SessionTerminator sessionTerminator;

    public PrivacyController(
            GdprService gdpr,
            CurrentUserProvider currentUserProvider,
            SessionTerminator sessionTerminator) {
        this.gdpr = gdpr;
        this.currentUserProvider = currentUserProvider;
        this.sessionTerminator = sessionTerminator;
    }

    @GetMapping("/privacy")
    public String privacyPage() {
        return "user/privacy";
    }

    /**
     * Deletes the account after confirming the password.
     *
     * <p>The session is invalidated explicitly: leaving a signed-in session pointing at a user
     * that no longer exists would produce confusing failures on the next request.
     */
    @PostMapping("/privacy/delete-account")
    public String deleteAccount(
            @RequestParam String password,
            HttpServletRequest request,
            RedirectAttributes redirectAttributes) {

        CurrentUser user = currentUserProvider.get();

        if (!gdpr.deleteAccount(user.id(), password)) {
            redirectAttributes.addFlashAttribute("errorKey", "privacy.delete.wrongPassword");
            return "redirect:/privacy";
        }

        sessionTerminator.endSession(request);
        return "redirect:/login?deleted";
    }
}
