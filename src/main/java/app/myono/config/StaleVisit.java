package app.myono.config;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.web.session.InvalidSessionStrategy;
import org.springframework.security.web.util.matcher.RequestMatcher;

import app.myono.dto.TextLimits;
import app.myono.security.SessionTerminator;

/**
 * What a visit whose session is gone gets: the cookie of a session the server no longer has (a release,
 * thirty minutes), and a form whose CSRF token is missing or does not match (taglio 10, D1, 27/09; the token in a
 * cookie since 14/11, {@code FormTokens}).
 *
 * <p><b>Two doors, one rule.</b> Spring sends a refused CSRF token by two roads, and they are not the ones
 * they look like: a request with no token cookie at all ({@code MissingCsrfTokenException} - the browser was closed,
 * the cookies cleared, or there was none) goes to the <em>invalid session strategy</em>, and only a token that does
 * not match the cookie goes to the access-denied handler. The plan of taglio 10 corrected the second and
 * would have changed nothing: the case that happens is the first (critica del server, E1). So this object is
 * both: the invalid session strategy, and the anonymous branch of {@code SecurityConfig.staleFormOr403}.
 *
 * <ul>
 *   <li><b>A form sent by another site</b> ({@code Sec-Fetch-Site: cross-site}, or an {@code Origin} that is not
 *       ours) is a 403 where it stands, with no session and no cookie (S-238, giro 10, 03/10). The athlete's
 *       {@code SameSite=Lax} cookie does not travel with it, and the {@code Set-Cookie: JSESSIONID} of the answer
 *       replaced hers: a page that posted a form to Myono signed out anybody without «Mantieni l'accesso». The new
 *       CSRF cookie would have done the same to her open pages, and {@code FormTokens} does not write it.
 *   <li><b>{@code POST /register}</b> is drawn again from the request itself, with what was typed: the name, the
 *       address, the date and the colour, and the sentence {@code register.expired} - a forward to
 *       {@link #SIGN_UP_AGAIN}, no redirect and no session. Before taglio 10 it went to the <em>sign-in</em> page with
 *       «La sessione è scaduta. Inserisci di nuovo le credenziali.» - somebody with no account and no credentials, and
 *       with everything they had written lost; until 14/11 the fields travelled in a flash, in a session opened for
 *       it, and a loop of such requests from one address filled the memory. Never the passwords, never the consents:
 *       a tick given back after a security refusal is not a tick of this submission. And only when the request says
 *       it comes from here ({@code Sec-Fetch-Site: same-origin}, or the {@code Origin} of {@code app.public-base-url}):
 *       another site can post the form from somebody's browser, and would fill it with its own address (E4).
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
 * <p><b>No answer opens a session</b> (14/11): each clears a dead cookie, if one came, and that is all it keeps. Before
 * S-238 every refused {@code POST} without a cookie and every invented cookie on a protected page held a session for
 * half an hour, and until 14/11 the stale sign-up still did, for its flash. Every value given back is cut to its
 * field's limit (S-087): a request written by hand does not become a page of any size.
 *
 * <p>Not the <em>expired</em> session of {@code SecurityConfig.expiredSession}: that is a session the server
 * still has and has closed (the limit of three, a password changed elsewhere), and it has its own door.
 */
public final class StaleVisit implements InvalidSessionStrategy {

    /** The form that is drawn again after a refused token. */
    static final String SIGN_UP = "/register";

    /**
     * Where a refused sign-up is forwarded, to be drawn again from the request ({@code AuthController.signUpAgain}): a
     * path of its own, because the forward keeps the method, and {@code POST /register} would register.
     */
    public static final String SIGN_UP_AGAIN = "/register/expired";

    /** Where a form from another site is refused: the 403 page, which a signed-in athlete reads as hers. */
    static final String REFUSED = "/error/403";

    /** The request attribute {@code AuthController.signUpAgain} reads the typed fields from. */
    public static final String KEPT = "staleSignUp";

    /** A date as the form sends it, {@code 1990-01-01}. */
    private static final int A_DATE = 10;

    /** The phone's name, and the ten sports with their commas. */
    private static final int A_WORD = 10;
    private static final int A_LIST = 120;

    private final RequestMatcher publicPages;
    /** The origins of {@code app.public-base-url}, lower case: one or more addresses the site is reached through. */
    private final java.util.Set<String> publicOrigins;

    /**
     * @param publicPages   the pages anybody may open, the list {@code SecurityConfig} opens
     * @param publicBaseUrl {@code app.public-base-url}, one address or several separated by commas: a same-site form
     *                      carries the origin of one of them; empty is none
     */
    public StaleVisit(RequestMatcher publicPages, String publicBaseUrl) {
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

        if (signedIn()) {
            // A signed-in athlete whose form has no token cookie (14/11): with the token in the session this door saw
            // only strangers, and since it lives in a cookie a live session can arrive here too. Who is refused decides
            // first, as in SecurityConfig.staleFormOr403: the ordinary 403, not «la sessione è scaduta» to somebody
            // whose session is there.
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            request.getRequestDispatcher(REFUSED).forward(request, response);
            return;
        }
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
        // The dead cookie is cleared rather than replaced by a session (verifica del server del taglio 10, F2, and
        // S-238 for the rest): a session opened for each answer meant that a thousand requests with a thousand
        // invented cookies - or with none, on a POST - kept a thousand sessions in memory for half an hour. The request
        // that follows comes without the cookie, so there is no loop.
        forgetADeadCookie(request, response);
        if ("POST".equals(method) && SIGN_UP.equals(path)) {
            // The form drawn again from this very request (14/11): the page carries the token of the cookie this
            // answer has - the one that came, or the one the CSRF filter has just written - so the second press of
            // «Crea account» passes. What was typed goes in a request attribute, only when the request says it comes
            // from here: one that does not say it gets the empty form with the same sentence.
            if (fromHere(request)) {
                request.setAttribute(KEPT, typedFields(request));
            }
            request.getRequestDispatcher(SIGN_UP_AGAIN).forward(request, response);
            return;
        }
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

    /** Whether somebody is signed in on this request: the question both doors ask first. */
    static boolean signedIn() {
        org.springframework.security.core.Authentication who =
                org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        return who != null && who.isAuthenticated()
                && !(who instanceof org.springframework.security.authentication.AnonymousAuthenticationToken);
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
     * session. The same question decides whether a write gets a CSRF cookie ({@code FormTokens}): one rule, so the
     * refusal and the cookie cannot disagree.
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
        keep(kept, "confirmEmail", request.getParameter("confirmEmail"), TextLimits.EMAIL);
        keep(kept, "otherSport", request.getParameter("otherSport"), TextLimits.OTHER_SPORT_NAME);
        keep(kept, "phone", request.getParameter("phone"), A_WORD);
        String[] sports = request.getParameterValues("sports");
        if (sports != null) {
            keep(kept, "sports", String.join(",", sports), A_LIST);
        }
        return kept;
    }

    private static void keep(Map<String, String> kept, String name, String value, int most) {
        if (value != null && !value.isBlank()) {
            kept.put(name, value.length() > most ? value.substring(0, most) : value);
        }
    }

    /**
     * The origin of every address in the list, without the ones that cannot be read. There can be more than one: from
     * 12/11 to 22/11 the domain of before the change of name was in the list too, for the app that opened it.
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
