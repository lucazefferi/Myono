package app.hybrx.security;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import app.hybrx.model.AccountStatus;
import app.hybrx.repository.UserAccountRepository;

/**
 * Ends sessions: this request's, the athlete's others, and those of accounts closed by hand.
 *
 * <p>Small on purpose. Touching {@link SecurityContextHolder} is confined to this package so that
 * "who is signed in?" has exactly one owner (spec §7.6) — a rule an ArchUnit test enforces, and
 * which caught the first version of the account-deletion flow reaching for it from a controller.
 */
@Component
public class SessionTerminator {

    /** How many accounts one query asks about: PostgreSQL takes at most 32,767 parameters. */
    private static final int ASKED_AT_ONCE = 1_000;

    private final SessionRegistry sessions;
    private final UserAccountRepository accounts;

    public SessionTerminator(SessionRegistry sessions, UserAccountRepository accounts) {
        this.sessions = sessions;
        this.accounts = accounts;
    }

    /**
     * Expires, within a minute, every session of an account that is no longer active.
     *
     * <p>The account's state was read at sign-in and at the remember-me, and never again: the
     * principal in the session kept the state of that moment, so an account suspended by hand
     * (OPERAZIONI.md, "who is waiting") went on with the session it had, and one request every half
     * hour kept it alive for ever (scan S-114). The same for an account deleted from another device,
     * whose session pointed at rows that were gone. One query a minute for everybody signed in, by
     * primary key - not one per request; an expired session is signed out by the concurrency filter
     * on its next request, as after a password change, and the remember-me cannot bring it back,
     * because it checks the state itself.
     */
    @Scheduled(fixedDelay = 1, initialDelay = 1, timeUnit = TimeUnit.MINUTES)
    public void endSessionsOfClosedAccounts() {
        List<CurrentUserPrincipal> signedIn = sessions.getAllPrincipals().stream()
                .filter(CurrentUserPrincipal.class::isInstance)
                .map(CurrentUserPrincipal.class::cast)
                .toList();
        for (int from = 0; from < signedIn.size(); from += ASKED_AT_ONCE) {
            List<CurrentUserPrincipal> slice = signedIn.subList(from, Math.min(from + ASKED_AT_ONCE, signedIn.size()));
            Set<UUID> active = accounts.findIdsInState(
                    slice.stream().map(CurrentUserPrincipal::userId).toList(), AccountStatus.ACTIVE.id());
            for (CurrentUserPrincipal principal : slice) {
                if (!active.contains(principal.userId())) {
                    sessions.getAllSessions(principal, false).forEach(SessionInformation::expireNow);
                }
            }
        }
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
