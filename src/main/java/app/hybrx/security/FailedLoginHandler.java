package app.hybrx.security;

import java.io.IOException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;

import app.hybrx.util.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * What happens after a sign-in that did not work: where the browser goes, and the line it leaves.
 *
 * <p><b>The line is new</b> (scan S-018). The handler used to redirect and nothing else, and the
 * {@code SECURITY} log spoke only when the throttle fired - so somebody guessing one account's
 * password slowly, under the limit, left no trace at all. Now every failure writes one line: the
 * client address and the salted pseudonym of the address typed ({@link LoginThrottleFilter#pseudonym}),
 * never the address itself and never anything from the password field. Info, not warn: a mistyped
 * password is the ordinary case, and what an operator looks for is a pattern across many lines.
 *
 * <p><b>The pending and suspended messages need the password.</b> Spring checks "locked" and "disabled"
 * before the password, so a {@link LockedException} or a {@link DisabledException} alone would tell anybody
 * that an address exists. The message is shown only when the password presented actually matches: it is
 * useful only to somebody who has just proved they know the credential. A suspended account reads that it
 * is suspended ({@code ?suspended}), not that it is waiting to be activated (taglio 10, D3, 27/09): it used
 * to be told «ti contattiamo a breve», about a mail that would not come.
 *
 * <p><b>And the address comes back</b> (taglio 10, D2): a flash for the sign-in page with what was typed in
 * the address field, cut where the field stops, and whether «Mantieni l'accesso» was ticked - never anything
 * from the password field. Before, a letter wrong in the password meant typing the whole address again on a
 * phone. Through the DispatcherServlet's flash maps ({@code BoundedFlashMaps}, at most five a session), with
 * the page it is for named, or the first request of the session would take it (critica del server, E3).
 */
public final class FailedLoginHandler implements AuthenticationFailureHandler {

    private static final Logger securityLog = LoggerFactory.getLogger("SECURITY");

    private final ClientIpResolver clientIp;
    private final UserDetailsService users;
    private final PasswordEncoder passwords;
    private final org.springframework.web.servlet.FlashMapManager flashMaps;

    public FailedLoginHandler(ClientIpResolver clientIp, UserDetailsService users,
            PasswordEncoder passwords, org.springframework.web.servlet.FlashMapManager flashMaps) {
        this.clientIp = clientIp;
        this.users = users;
        this.passwords = passwords;
        this.flashMaps = flashMaps;
    }

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
            AuthenticationException failure) throws IOException {
        String email = request.getParameter("username");
        securityLog.info("Login failed ip={} emailHash={}", clientIp.resolve(request),
                email == null ? "none" : LoginThrottleFilter.pseudonym(email.strip().toLowerCase()));
        String reason = !passwordMatches(request, failure) ? "error"
                : failure instanceof LockedException ? "suspended" : "pending";
        keepTheAddress(request, response);
        response.sendRedirect(request.getContextPath() + "/login?" + reason);
    }

    /** The flash of the sign-in page: the address, cut to its field, and the tick. Nothing else. */
    private void keepTheAddress(HttpServletRequest request, HttpServletResponse response) {
        org.springframework.web.servlet.FlashMap kept = new org.springframework.web.servlet.FlashMap();
        String email = request.getParameter("username");
        if (email != null && !email.isBlank()) {
            kept.put("signInEmail", app.hybrx.dto.TextLimits.clip(email, app.hybrx.dto.TextLimits.EMAIL));
        }
        kept.put("signInRemember", request.getParameter("remember-me") != null);
        kept.setTargetRequestPath(request.getContextPath() + "/login");
        flashMaps.saveOutputFlashMap(kept, request, response);
    }

    private boolean passwordMatches(HttpServletRequest request, Exception failure) {
        if (!(failure instanceof DisabledException) && !(failure instanceof LockedException)) return false;
        String username = request.getParameter("username");
        String presented = request.getParameter("password");
        if (username == null || presented == null) return false;
        try {
            return passwords.matches(presented, users.loadUserByUsername(username).getPassword());
        } catch (RuntimeException ignored) {
            // Authentication already failed; lookup/encoding trouble must not disclose a different result.
            return false;
        }
    }
}
