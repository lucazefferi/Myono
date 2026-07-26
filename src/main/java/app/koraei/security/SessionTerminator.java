package app.koraei.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Ends the current session.
 *
 * <p>Small on purpose. Touching {@link SecurityContextHolder} is confined to this package so that
 * "who is signed in?" has exactly one owner (spec §7.6) — a rule an ArchUnit test enforces, and
 * which caught the first version of the account-deletion flow reaching for it from a controller.
 */
@Component
public class SessionTerminator {

    /**
     * Invalidates the HTTP session and clears the authentication.
     *
     * <p>Used after deleting an account: leaving a signed-in session pointing at a user that no
     * longer exists would produce confusing failures on the very next request.
     */
    public void endSession(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
    }
}
