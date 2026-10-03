package app.hybrx.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;

/**
 * Where the CSRF token is kept - in the session, as Spring keeps it - and the only requests that may open a
 * session to keep it.
 *
 * <p>Spring's repository opens a session for every token it saves, and it saves one whenever a token is asked
 * for and the request has none: the page that draws the layout, and the CSRF check of a request without a cookie,
 * which generates a token only to find that the request does not carry it. Two defects of the scan, giro 10
 * (03/10), both measured on a local instance:
 * <ul>
 *   <li><b>S-238</b>: every {@code POST} without a cookie opened a session for a token nobody would ever send -
 *       5000 of them were 5663 sessions held for half an hour, and the sign-in limiter never saw them, because the
 *       token refuses first. And when the {@code POST} came from another site, the browser of a signed-in athlete
 *       received {@code Set-Cookie: JSESSIONID} for it, and lost its own session ({@code StaleVisit} has the
 *       other half).
 *   <li><b>S-202, reopened</b>: the count per network of 24/09 looked at the {@code GET}s of {@code /login} and
 *       {@code /register}; {@code HEAD} of the same pages, {@code /login/throttled} and the error pages draw the
 *       layout as well, and each opened a session, uncounted.
 * </ul>
 *
 * <p>So a token is kept in a session that exists, and a new session is opened for one only on the visit
 * {@link LoginThrottleFilter} counts - a {@code GET} of one of the two public forms. Anywhere else the token is
 * still drawn into the page, and simply not kept: none of those pages has a form a stranger can send (the error
 * pages offer a stranger nothing to post; {@code /login/throttled} is reached by the forward of a sign-in that
 * passed the token check, so it has its session). The token stays in the session (decided on 24/09); what
 * changes is only who may open one for it.
 */
public final class FormTokens implements CsrfTokenRepository {

    private final HttpSessionCsrfTokenRepository session = new HttpSessionCsrfTokenRepository();

    @Override
    public CsrfToken generateToken(HttpServletRequest request) {
        return session.generateToken(request);
    }

    @Override
    public void saveToken(CsrfToken token, HttpServletRequest request, HttpServletResponse response) {
        if (token != null && request.getSession(false) == null
                && !LoginThrottleFilter.isAFirstVisitToAPublicForm(request)) {
            return;
        }
        session.saveToken(token, request, response);
    }

    @Override
    public CsrfToken loadToken(HttpServletRequest request) {
        return session.loadToken(request);
    }
}
