package app.koraei.controller;

import java.io.IOException;
import java.time.Duration;
import java.time.LocalDate;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.koraei.security.CurrentUser;
import app.koraei.security.CurrentUserProvider;
import app.koraei.security.SessionTerminator;
import app.koraei.service.GdprService;
import app.koraei.util.RateLimiter;

/**
 * Export and account deletion (RF-12).
 *
 * <p>Both are the athlete exercising rights they have over their own data, so the page states
 * plainly what each does — particularly that deletion cannot be undone.
 */
@Controller
public class PrivacyController {

    private final GdprService gdpr;
    private final CurrentUserProvider currentUserProvider;
    private final SessionTerminator sessionTerminator;
    private final RateLimiter rateLimiter;

    public PrivacyController(
            GdprService gdpr,
            CurrentUserProvider currentUserProvider,
            SessionTerminator sessionTerminator,
            RateLimiter rateLimiter) {
        this.gdpr = gdpr;
        this.currentUserProvider = currentUserProvider;
        this.sessionTerminator = sessionTerminator;
        this.rateLimiter = rateLimiter;
    }

    @GetMapping("/privacy")
    public String privacyPage() {
        return "user/privacy";
    }

    /**
     * Streams the athlete's data as a ZIP.
     *
     * <p>Limited to one a day: assembling an export reads everything the athlete owns, and there
     * is no legitimate reason to do that repeatedly (spec §7.9).
     */
    @PostMapping("/privacy/export")
    public void export(HttpServletResponse response, RedirectAttributes redirectAttributes)
            throws IOException {

        CurrentUser user = currentUserProvider.get();

        if (!rateLimiter.tryConsume("export:user:" + user.id(), 1, Duration.ofDays(1))) {
            response.sendRedirect("/privacy?error=rate");
            return;
        }

        String filename = "koraei-export-" + LocalDate.now() + ".zip";
        response.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"");

        gdpr.exportTo(user.id(), response.getOutputStream());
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
