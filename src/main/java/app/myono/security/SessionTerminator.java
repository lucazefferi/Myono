package app.myono.security;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.CompositeLogoutHandler;
import org.springframework.security.web.authentication.logout.CookieClearingLogoutHandler;
import org.springframework.security.web.authentication.logout.HeaderWriterLogoutHandler;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.security.web.header.writers.ClearSiteDataHeaderWriter;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import app.myono.model.AccountStatus;
import app.myono.repository.UserAccountRepository;

/**
 * Ends sessions: this request's, the athlete's others, and those of accounts closed by hand.
 *
 * <p>Small on purpose. Touching {@link SecurityContextHolder} is confined to this package so that
 * "who is signed in?" has exactly one owner (spec §7.6) — a rule an ArchUnit test enforces, and
 * which caught the first version of the account-deletion flow reaching for it from a controller.
 */
@Component
public class SessionTerminator {

    /** The servlet container's session cookie. */
    private static final String SESSION_COOKIE = "JSESSIONID";

    /**
     * Only the session cookie, with the path and the name the two ways out clear it with: for a visit with the
     * cookie of a session the server no longer has ({@code StaleVisit}: a public page since the verifica del server
     * del taglio 10, F2; every answer but the stale sign-up since S-238), where opening a new session for it filled
     * the memory one invented cookie at a time.
     */
    public static final LogoutHandler FORGET_THE_SESSION = new CookieClearingLogoutHandler(SESSION_COOKIE);

    /**
     * What a browser must not keep once the athlete is gone: the session and remember-me cookies (the
     * remember-me one under both its names, the one of today and the one it had until 12/11),
     * and the site's storage ({@code Clear-Site-Data: "storage"}, for the pages htmx saved before
     * S-121; the header only goes out over HTTPS, which is every request behind the edge).
     *
     * <p>One handler for the two ways out. The logout had it and the account deletion did not: a
     * deleted account left its remember-me cookie and its saved pages on a shared computer (scan,
     * giro 3, S-178).
     */
    public static final LogoutHandler FORGET_THE_BROWSER = new CompositeLogoutHandler(
            new CookieClearingLogoutHandler(SESSION_COOKIE, GracefulRememberMeServices.COOKIE),
            new HeaderWriterLogoutHandler(new ClearSiteDataHeaderWriter(ClearSiteDataHeaderWriter.Directive.STORAGE)));

    /** How many accounts one query asks about: PostgreSQL takes at most 32,767 parameters. */
    private static final int ASKED_AT_ONCE = 1_000;

    private final SessionRegistry sessions;
    private final UserAccountRepository accounts;

    private app.myono.service.push.PushDevices pushDevices;

    public SessionTerminator(SessionRegistry sessions, UserAccountRepository accounts) {
        this.sessions = sessions;
        this.accounts = accounts;
    }

    /** I telefoni delle notifiche, che se ne vanno con le altre sessioni ({@link #endOtherSessions}). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setPushDevices(app.myono.service.push.PushDevices pushDevices) {
        this.pushDevices = pushDevices;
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
     * Expires now every session of this account, wherever it is open: for an account an admin has just deleted
     * ({@code AdminUsers.deleteAccount}, 22/11), which would otherwise go on with sessions pointing at rows that are gone
     * until {@link #endSessionsOfClosedAccounts} came round, up to a minute later. The remembered devices are already
     * gone with the account ({@code UserService.deleteAccount}), so the remember-me cannot bring a session back.
     */
    public void endSessionsOf(UUID userId) {
        for (Object principal : sessions.getAllPrincipals()) {
            if (principal instanceof CurrentUserPrincipal signedIn && signedIn.userId().equals(userId)) {
                sessions.getAllSessions(principal, false).forEach(SessionInformation::expireNow);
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
     *
     * <p>Dal 28/11 se ne vanno anche i telefoni delle notifiche dell'atleta, tutti: una sessione chiusa non apre più l'app,
     * ma il suo telefono continuava a ricevere le prime righe dei messaggi del coach (revisione delle notifiche). Il telefono
     * di chi cambia la password si registra di nuovo alla prossima apertura dell'app.
     */
    public void endOtherSessions(HttpServletRequest request) {
        endOtherSessionsKeepingPhones(request);
        Authentication signedIn = SecurityContextHolder.getContext().getAuthentication();
        if (pushDevices != null && signedIn != null
                && signedIn.getPrincipal() instanceof CurrentUserPrincipal athlete) {
            pushDevices.forgetAll(athlete.userId());
        }
    }

    /**
     * Expires the other sessions and leaves the phones registered for notifications: for an athlete who starts over
     * (25/12), who is shutting nobody out. A remembered device signs in again by itself, and meets the onboarding.
     */
    public void endOtherSessionsKeepingPhones(HttpServletRequest request) {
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
     * Invalidates the HTTP session, clears the authentication, and tells the browser to forget the
     * account the way a logout does ({@link #FORGET_THE_BROWSER}).
     *
     * <p>Used after deleting an account: leaving a signed-in session pointing at a user that no
     * longer exists would produce confusing failures on the very next request - on this device and
     * on every other one, so the other sessions are expired first.
     */
    public void endSession(HttpServletRequest request, HttpServletResponse response) {
        endOtherSessions(request);
        FORGET_THE_BROWSER.logout(request, response, SecurityContextHolder.getContext().getAuthentication());
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
    }
}
