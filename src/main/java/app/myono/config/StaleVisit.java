package app.myono.config;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.web.session.InvalidSessionStrategy;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.servlet.FlashMap;
import org.springframework.web.servlet.FlashMapManager;

import app.myono.dto.TextLimits;
import app.myono.model.Accent;
import app.myono.security.SessionTerminator;

/**
 * What a visit whose session is gone gets: the cookie of a session the server no longer has (a release,
 * thirty minutes), and a form whose CSRF token belonged to it (taglio 10, D1, 27/09).
 *
 * <p><b>Two doors, one rule.</b> Spring sends a refused CSRF token by two roads, and they are not the ones
 * they look like: a token that was never in the session ({@code MissingCsrfTokenException} - the session
 * went, or there was none) goes to the <em>invalid session strategy</em>, and only a token that does not
 * match a live session goes to the access-denied handler. The plan of taglio 10 corrected the second and
 * would have changed nothing: the case that happens is the first (critica del server, E1). So this object is
 * both: the invalid session strategy, and the anonymous branch of {@code SecurityConfig.staleFormOr403}.
 *
 * <ul>
 *   <li><b>A form sent by another site</b> ({@code Sec-Fetch-Site: cross-site}, or an {@code Origin} that is not
 *       ours) is a 403 where it stands, with no session and no cookie (S-238, giro 10, 03/10). The athlete's
 *       {@code SameSite=Lax} cookie does not travel with it, and the {@code Set-Cookie: JSESSIONID} of the answer
 *       replaced hers: a page that posted a form to Hybrx signed out anybody without «Mantieni l'accesso».
 *   <li><b>{@code POST /register}</b> goes back to {@code /register?scaduta}, with what was typed: the name,
 *       the address, the date and the colour. Before, it went to the <em>sign-in</em> page with «La sessione è
 *       scaduta. Inserisci di nuovo le credenziali.» - somebody with no account and no credentials, and with
 *       everything they had written lost. Never the passwords, never the consents: a tick given back after a
 *       security refusal is not a tick of this submission. And only when the request says it comes from here
 *       ({@code Sec-Fetch-Site: same-origin}, or the {@code Origin} of {@code app.public-base-url}): another site
 *       can post the form from somebody's browser, and would fill it with its own address (E4).
 *   <li><b>A {@code GET} of a public page</b> - the vetrina, registration, the notice, the terms, the assets -
 *       comes back to itself, with the dead cookie cleared and no session opened: an invitation to
 *       {@code /register} opened on a phone that still had the cookie of an earlier visit landed on the sign-in
 *       page with «La sessione è scaduta», before a letter was typed (E1); and a session opened for every such
 *       request let invented cookies fill the memory (F2). The sign-in page is not among them: there «expired»
 *       is true.
 *   <li><b>Everything else</b> goes to {@code /login?expired}, as before - an htmx request with
 *       {@code HX-Redirect}, because a redirect the XHR followed would put the sign-in page inside its target.
 * </ul>
 *
 * <p><b>A session is opened by one answer only</b>: the stale sign-up from here, whose flash lives in it. Every
 * other answer clears a dead cookie, if one came, and opens nothing (S-238): the page it sends to opens its own
 * session when it draws a form, and only there, counted ({@code FormTokens}, {@code LoginThrottleFilter}). Before,
 * every refused {@code POST} without a cookie and every invented cookie on a protected page held a session for
 * half an hour.
 *
 * <p>The flash goes through {@link BoundedFlashMaps} - the DispatcherServlet's, at most five per session
 * (S-201) - and names its page: without a target the first request of the session to reach the
 * DispatcherServlet would take it, another tab or an asset (E3). Every value is cut to its field's limit
 * (S-087): a request written by hand does not fill the session.
 *
 * <p>Not the <em>expired</em> session of {@code SecurityConfig.expiredSession}: that is a session the server
 * still has and has closed (the limit of three, a password changed elsewhere), and it has its own door.
 */
public final class StaleVisit implements InvalidSessionStrategy {

    /** The page that comes back to itself after a refused token. */
    static final String SIGN_UP = "/register";

    /** Where a form from another site is refused: the 403 page, which a signed-in athlete reads as hers. */
    static final String REFUSED = "/error/403";

    /** The flash attribute {@code AuthController.registerPage} reads the typed fields from. */
    public static final String KEPT = "staleSignUp";

    /** A date as the form sends it, {@code 1990-01-01}. */
    private static final int A_DATE = 10;

    private final FlashMapManager flashMaps;
    private final RequestMatcher publicPages;
    /** The origins of {@code app.public-base-url}, lower case: the new address and, while old apps open it, the old. */
    private final java.util.Set<String> publicOrigins;

    /**
     * @param flashMaps     the DispatcherServlet's flash maps ({@link BoundedFlashMaps})
     * @param publicPages   the pages anybody may open, the list {@code SecurityConfig} opens
     * @param publicBaseUrl {@code app.public-base-url}, one address or several separated by commas: a same-site form
     *                      carries the origin of one of them; empty is none
     */
    public StaleVisit(FlashMapManager flashMaps, RequestMatcher publicPages, String publicBaseUrl) {
        this.flashMaps = flashMaps;
        this.publicPages = publicPages;
        this.publicOrigins = originsOf(publicBaseUrl);
    }

    @Override
    public void onInvalidSessionDetected(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        answer(request, response);
    }

    /** The answer, for either door. */
    public void answer(HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
        String context = request.getContextPath();
        String path = request.getRequestURI().substring(context.length());
        String method = request.getMethod();
        boolean reading = "GET".equals(method) || "HEAD".equals(method);

        if (!reading && fromElsewhere(request)) {
            // A form another site sent from somebody's browser (S-238, giro 10): the athlete's SameSite=Lax cookie
            // did not come with it, so whatever this answer wrote under that name - a new session, a cleared cookie -
            // would replace hers, and without «Mantieni l'accesso» she was signed out by a page she only visited.
            // Refused where it stands, with no session and no cookie; her session is untouched, and the page's
            // button takes her back to it. Only for a form: a link from another site is a GET, and an athlete
            // following one after a release must still reach her page.
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            request.getRequestDispatcher(REFUSED).forward(request, response);
            return;
        }
        if ("POST".equals(method) && SIGN_UP.equals(path)) {
            // The one answer that opens a session: the flash of what was typed lives in it, and the form we send
            // back to carries a fresh token and a cookie the server knows, so the round trip is not repeated. Only
            // when there is something to keep: a request that does not say it comes from here gets the empty form,
            // and the session the form opens when it is drawn, counted under S-202. The session is opened by saving the
            // flash (SessionFlashMapManager takes its lock on request.getSession()); until 13/11 a getSession(true)
            // here said it twice, and SpotBugs read it as a call whose answer is thrown away.
            if (fromHere(request)) {
                FlashMap kept = new FlashMap();
                kept.put(KEPT, typedFields(request));
                kept.setTargetRequestPath(context + SIGN_UP);
                flashMaps.saveOutputFlashMap(kept, request, response);
            } else {
                forgetADeadCookie(request, response);
            }
            app.myono.security.Redirects.TO_THIS_SITE.sendRedirect(request, response, SIGN_UP + "?scaduta");
            return;
        }
        // Everywhere else the dead cookie is cleared rather than replaced by a session (verifica del server del
        // taglio 10, F2, and S-238 for the rest): a session opened for each answer meant that a thousand requests
        // with a thousand invented cookies - or with none, on a POST - kept a thousand sessions in memory for half
        // an hour, on pages S-202 does not count. The request that follows comes without the cookie, so there is
        // no loop; the sign-in form opens the session for its token when it is drawn, under S-202.
        forgetADeadCookie(request, response);
        if (reading && publicPages.matches(request) && !"/login".equals(path) && onThisSite(path)) {
            String query = request.getQueryString();
            // The path is this site's (onThisSite, above): the strategy only adds the application's in front.
            app.myono.security.Redirects.TO_THIS_SITE.sendRedirect(request, response, path + (query == null ? "" : "?" + query));
            return;
        }
        String signIn = context + "/login?expired";
        if (request.getHeader("HX-Request") != null) {
            response.setStatus(HttpServletResponse.SC_NO_CONTENT);
            response.setHeader("HX-Redirect", signIn);
            return;
        }
        app.myono.security.Redirects.TO_THIS_SITE.sendRedirect(request, response, "/login?expired");
    }

    /**
     * Whether a path, copied into a redirect, stays on this site (13/11, SpotBugs UNVALIDATED_REDIRECT): {@code //host}
     * and {@code /\host} are read by a browser as another host. Spring Security's firewall refuses such a path before it
     * gets here; the check is also where the redirect is written, because a protection kept somewhere else is the one
     * that gets lost.
     */
    static boolean onThisSite(String path) {
        return path.startsWith("/") && !path.startsWith("//") && !path.startsWith("/\\");
    }

    /**
     * Clears the session cookie the request came with, when the server no longer has its session. Only then: a
     * request that brought no cookie has nothing to clear, and a {@code Max-Age=0} written to it would delete a
     * cookie the browser holds and did not send - the athlete's, on a form from another site. And not a live
     * session, which the access-denied door reaches with a token that does not match: that one stays.
     */
    private static void forgetADeadCookie(HttpServletRequest request, HttpServletResponse response) {
        if (request.getRequestedSessionId() != null && request.getSession(false) == null) {
            SessionTerminator.FORGET_THE_SESSION.logout(request, response, null);
        }
    }

    /**
     * Whether the refused form says it was sent by another site: {@code Sec-Fetch-Site} {@code cross-site} or
     * {@code same-site} ({@code none} is the person's own gesture, never a page), or - from a browser that does not
     * send it - an {@code Origin} that is none of {@code app.public-base-url}. A request that says neither (a script, a
     * test) is not called foreign: it has no athlete's cookie to replace, and since S-238 no answer to it opens a
     * session.
     */
    boolean fromElsewhere(HttpServletRequest request) {
        String site = request.getHeader("Sec-Fetch-Site");
        if (site != null) {
            return "cross-site".equals(site) || "same-site".equals(site);
        }
        String origin = request.getHeader("Origin");
        return origin != null && !publicOrigins.isEmpty() && !isOurs(origin);
    }

    /**
     * Whether the refused form says it was sent from this application's own page. The browser writes these
     * headers, and a page cannot: {@code Sec-Fetch-Site} on every current browser, {@code Origin} on a POST.
     */
    boolean fromHere(HttpServletRequest request) {
        if ("same-origin".equals(request.getHeader("Sec-Fetch-Site"))) {
            return true;
        }
        String origin = request.getHeader("Origin");
        return origin != null && isOurs(origin);
    }

    private boolean isOurs(String origin) {
        return publicOrigins.contains(origin.strip().toLowerCase(java.util.Locale.ROOT));
    }

    /** What comes back into the form, each value cut to its field; never a password, never a consent. */
    private static Map<String, String> typedFields(HttpServletRequest request) {
        Map<String, String> kept = new LinkedHashMap<>();
        keep(kept, "displayName", request.getParameter("displayName"), TextLimits.DISPLAY_NAME);
        keep(kept, "email", request.getParameter("email"), TextLimits.EMAIL);
        keep(kept, "birthDate", request.getParameter("birthDate"), A_DATE);
        Accent.fromId(request.getParameter("preferredAccent"))
                .ifPresent(accent -> kept.put("preferredAccent", accent.id()));
        return kept;
    }

    private static void keep(Map<String, String> kept, String name, String value, int most) {
        if (value != null && !value.isBlank()) {
            kept.put(name, value.length() > most ? value.substring(0, most) : value);
        }
    }

    /**
     * The origin of every address in the list, without the ones that cannot be read. Two since 12/11: the app
     * became Myono on a new domain, and the builds installed before that still open the old one.
     */
    static java.util.Set<String> originsOf(String baseUrls) {
        if (baseUrls == null) {
            return java.util.Set.of();
        }
        return java.util.Arrays.stream(baseUrls.split(","))
                .map(StaleVisit::originOf)
                .filter(origin -> !origin.isEmpty())
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    /** {@code https://host[:port]} of a base URL, lower case, without a path; empty when there is none. */
    static String originOf(String baseUrl) {
        if (baseUrl == null || baseUrl.isBlank()) {
            return "";
        }
        try {
            java.net.URI uri = java.net.URI.create(baseUrl.strip());
            if (uri.getScheme() == null || uri.getHost() == null) {
                return "";
            }
            return (uri.getScheme() + "://" + uri.getHost() + (uri.getPort() < 0 ? "" : ":" + uri.getPort()))
                    .toLowerCase(java.util.Locale.ROOT);
        } catch (IllegalArgumentException notAUrl) {
            return "";
        }
    }
}
