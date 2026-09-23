package app.hybrx.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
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

    private final SessionRegistry sessions;

    public SessionTerminator(SessionRegistry sessions) {
        this.sessions = sessions;
    }

    /**
     * Expires every other session this athlete has open, and keeps the one making the request.
     *
     * <p>Changing the password used to revoke the remembered devices and nothing else: the session
     * of whoever the athlete was trying to shut out stayed valid, and one request every half hour
     * kept it alive for ever (scan S-024). An expired session is signed out by the concurrency
     * filter on its next request; its remember-me cookie is already worthless, because the password
     * change revoked the tokens behind it.
     */
    public void endOtherSessions(HttpServletRequest request) {
        Authentication signedIn = SecurityContextHolder.getContext().getAuthentication();
        if (signedIn == null) {
            return;
        }
        HttpSession current = request.getSession(false);
        String keep = current == null ? null : current.getId();
        for (SessionInformation session : sessions.getAllSessions(signedIn.getPrincipal(), false)) {
            if (!session.getSessionId().equals(keep)) {
                session.expireNow();
            }
        }
    }

    /**
     * Invalidates the HTTP session and clears the authentication.
     *
     * <p>Used after deleting an account: leaving a signed-in session pointing at a user that no
     * longer exists would produce confusing failures on the very next request - on this device and
     * on every other one, so the other sessions are expired first.
     */
    public void endSession(HttpServletRequest request) {
        endOtherSessions(request);
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
    }
}
