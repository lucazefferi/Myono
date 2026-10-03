package app.hybrx.config;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.web.session.InvalidSessionStrategy;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.servlet.FlashMap;
import org.springframework.web.servlet.FlashMapManager;

import app.hybrx.dto.TextLimits;
import app.hybrx.model.Accent;
import app.hybrx.security.SessionTerminator;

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

    /** The flash attribute {@code AuthController.registerPage} reads the typed fields from. */
    public static final String KEPT = "staleSignUp";

    /** A date as the form sends it, {@code 1990-01-01}. */
    private static final int A_DATE = 10;

    private final FlashMapManager flashMaps;
    private final RequestMatcher publicPages;
    private final String publicOrigin;

    /**
     * @param flashMaps     the DispatcherServlet's flash maps ({@link BoundedFlashMaps})
     * @param publicPages   the pages anybody may open, the list {@code SecurityConfig} opens
     * @param publicBaseUrl {@code app.public-base-url}, whose origin a same-site form carries; empty is none
     */
    public StaleVisit(FlashMapManager flashMaps, RequestMatcher publicPages, String publicBaseUrl) {
        this.flashMaps = flashMaps;
        this.publicPages = publicPages;
        this.publicOrigin = originOf(publicBaseUrl);
    }

    @Override
    public void onInvalidSessionDetected(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        answer(request, response);
    }

    /** The answer, for either door. */
    public void answer(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String context = request.getContextPath();
        String path = request.getRequestURI().substring(context.length());
        String method = request.getMethod();

        if ("POST".equals(method) && SIGN_UP.equals(path)) {
            // A new session, as Spring's own strategy opens: the flash lives in it, and the form we send back to
            // carries a fresh token and a cookie the server knows, so the round trip is not repeated.
            request.getSession(true);
            if (fromHere(request)) {
                FlashMap kept = new FlashMap();
                kept.put(KEPT, typedFields(request));
                kept.setTargetRequestPath(context + SIGN_UP);
                flashMaps.saveOutputFlashMap(kept, request, response);
            }
            response.sendRedirect(context + SIGN_UP + "?scaduta");
            return;
        }
        if (("GET".equals(method) || "HEAD".equals(method)) && publicPages.matches(request)
                && !"/login".equals(path)) {
            // The dead cookie is cleared rather than replaced by a session (verifica del server del taglio 10, F2):
            // a page anybody may open needs none, and a new one each time meant that a thousand GET / with a
            // thousand invented cookies kept a thousand sessions in memory for half an hour - on pages S-202 does
            // not count. The request that follows comes without the cookie, so there is no loop; a page that
            // wants a session for its form (registration) opens it then, under S-202.
            SessionTerminator.FORGET_THE_SESSION.logout(request, response, null);
            String query = request.getQueryString();
            response.sendRedirect(context + path + (query == null ? "" : "?" + query));
            return;
        }
        // The sign-in page draws its form with a token: the session it needs is opened here, as Spring's own
        // strategy does, so that /login?expired does not arrive with the dead cookie and come straight back.
        request.getSession(true);
        String signIn = context + "/login?expired";
        if (request.getHeader("HX-Request") != null) {
            response.setStatus(HttpServletResponse.SC_NO_CONTENT);
            response.setHeader("HX-Redirect", signIn);
            return;
        }
        response.sendRedirect(signIn);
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
        return !publicOrigin.isEmpty() && origin != null && publicOrigin.equalsIgnoreCase(origin.strip());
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
