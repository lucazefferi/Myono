package app.myono.security;

import java.io.IOException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;

import app.myono.util.ClientIpResolver;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * What happens after a sign-in that did not work: the page the browser gets, and the line it leaves.
 *
 * <p><b>The line is new</b> (scan S-018). The handler used to redirect and nothing else, and the
 * {@code SECURITY} log spoke only when the throttle fired - so somebody guessing one account's
 * password slowly, under the limit, left no trace at all. Now every failure writes one line: the
 * client address and the salted pseudonym of the address typed ({@link LoginThrottleFilter#pseudonym}),
 * never the address itself and never anything from the password field. Info, not warn: a mistyped
 * password is the ordinary case, and what an operator looks for is a pattern across many lines. The throttle
 * bounds them: a failure is an attempt the throttle let through.
 *
 * <p><b>The pending and suspended messages need the password, and the provider checks it first.</b> A
 * {@link LockedException} or a {@link DisabledException} alone would tell anybody that an address exists, so
 * they arrive only after the password matched ({@code SecurityConfig.passwordFirst}): the handler reads the
 * exception and checks nothing. It used to check the password again itself, because Spring looked at the state
 * first - and that second BCrypt made a wrong password on a pending or suspended account twice as slow as on
 * any other, which said who had signed up (scan S-248, giro 10, 03/10). A suspended account reads that it is
 * suspended, not that it is waiting to be activated (taglio 10, D3, 27/09). Anything else - a wrong password, an
 * unknown address, the database that did not answer ({@code InternalAuthenticationServiceException}) - reads «credenziali
 * non valide». A sign-in the password slot was too busy to check never gets here: {@code ServerBusyException} is not an
 * {@link AuthenticationException}, and {@link LoginThrottleFilter} answers it.
 *
 * <p><b>The page is drawn from the refused request itself</b> (14/11): a forward of the same POST to
 * {@link #REFUSED_VIEW}, where the address comes back in its field, cut where the field stops, with the tick of
 * «Mantieni l'accesso» - never anything from the password field (taglio 10, D2). Until 14/11 it was a redirect to
 * {@code /login?error} with the address in a flash, and the flash lived in a session opened for it: every wrong password
 * from a stranger was half an hour of memory. A forward opens nothing.
 */
public final class FailedLoginHandler implements AuthenticationFailureHandler {

    private static final Logger securityLog = LoggerFactory.getLogger("SECURITY");

    /**
     * Where a refused sign-in is forwarded to be drawn again ({@code AuthController.signInAgain}): a path of its own,
     * because the forward keeps the method and {@code POST /login} would be a sign-in again.
     */
    public static final String REFUSED_VIEW = "/login/refused";

    /** The request attribute with the key of the sentence the page shows. */
    public static final String NOTICE = "signInRefusal";

    private final ClientIpResolver clientIp;

    public FailedLoginHandler(ClientIpResolver clientIp) {
        this.clientIp = clientIp;
    }

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
            AuthenticationException failure) throws IOException, ServletException {
        String email = request.getParameter("username");
        securityLog.info("Login failed ip={} emailHash={}", clientIp.resolve(request),
                email == null ? "none" : LoginThrottleFilter.pseudonym(email.strip().toLowerCase()));
        String notice = failure instanceof LockedException ? "login.suspended"
                : failure instanceof DisabledException ? "login.pending" : "login.error";
        request.setAttribute(NOTICE, notice);
        // 401, not the 200 of a page drawn on the POST: a password manager reads a 200 as a sign-in that worked, and
        // offers to save what was typed (revisione del lotto B). The page is the same.
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        request.getRequestDispatcher(REFUSED_VIEW).forward(request, response);
    }
}
