package app.hybrx.security;

import java.io.IOException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.DisabledException;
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
 * <p><b>The redirect is unchanged.</b> Spring checks "disabled" before the password, so a
 * {@link DisabledException} alone would tell anybody that an address exists. The pending message is
 * shown only when the password presented actually matches: it is useful only to somebody who has
 * just proved they know the credential.
 */
public final class FailedLoginHandler implements AuthenticationFailureHandler {

    private static final Logger securityLog = LoggerFactory.getLogger("SECURITY");

    private final ClientIpResolver clientIp;
    private final UserDetailsService users;
    private final PasswordEncoder passwords;

    public FailedLoginHandler(ClientIpResolver clientIp, UserDetailsService users,
            PasswordEncoder passwords) {
        this.clientIp = clientIp;
        this.users = users;
        this.passwords = passwords;
    }

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
            AuthenticationException failure) throws IOException {
        String email = request.getParameter("username");
        securityLog.info("Login failed ip={} emailHash={}", clientIp.resolve(request),
                email == null ? "none" : LoginThrottleFilter.pseudonym(email.strip().toLowerCase()));
        response.sendRedirect(disabledPasswordMatches(request, failure)
                ? request.getContextPath() + "/login?pending"
                : request.getContextPath() + "/login?error");
    }

    private boolean disabledPasswordMatches(HttpServletRequest request, Exception failure) {
        if (!(failure instanceof DisabledException)) return false;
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
