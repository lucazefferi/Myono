package app.hybrx.controller;

import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.strava.StravaProperties;
import app.hybrx.service.strava.StravaSyncService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.net.URI;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.util.UriComponentsBuilder;

/** Browser endpoints for the user-owned OAuth connection. */
@Controller
public class StravaConnectionController {

    private static final Logger log = LoggerFactory.getLogger(StravaConnectionController.class);

    private static final String OAUTH_STATE = "strava.oauth.state";

    /**
     * Where every one of these actions returns to.
     *
     * <p>It used to be {@code /import}, a page nothing in the interface links to: pressing
     * "Connect" left the athlete on a bare page with no way back except the logo. Then it was the
     * dashboard, which was right while the card lived there. The card now has a page of its own,
     * and the anchor scrolls the athlete straight back to the button they pressed.
     */
    private static final String CARD = "/connections#strava-card";

    /**
     * The one permission the importer cannot work without.
     *
     * <p>{@code activity:read_all} rather than {@code activity:read} because an athlete's private
     * workouts are still their workouts, and a coach shown half a training week gives advice based
     * on a week that did not happen. It is also the only scope requested: nothing here writes to
     * Strava or reads another athlete's data.
     */
    private static final String REQUIRED_SCOPE = "activity:read_all";
    private final StravaProperties properties;
    private final StravaSyncService sync;
    private final CurrentUserProvider currentUser;
    private final SecureRandom random = new SecureRandom();
    private final String publicBaseUrl;

    /**
     * @param publicBaseUrl {@code app.public-base-url}, the origin the world reaches this
     *     deployment at. When set it is where the athlete is sent back to; when empty (local
     *     development) the request's own host is used, as before
     */
    public StravaConnectionController(StravaProperties properties, StravaSyncService sync,
            CurrentUserProvider currentUser,
            @org.springframework.beans.factory.annotation.Value("${app.public-base-url:}")
            String publicBaseUrl) {
        this.properties = properties;
        this.sync = sync;
        this.currentUser = currentUser;
        this.publicBaseUrl = publicBaseUrl == null ? "" : publicBaseUrl.strip();
    }

    @GetMapping("/connections/strava/connect")
    public String connect(HttpServletRequest request, RedirectAttributes flash) {
        if (!properties.enabled()) {
            log.warn("Strava connect attempted with incomplete configuration");
            flash.addFlashAttribute("stravaErrorKey", "strava.disabled");
            return "redirect:" + CARD;
        }
        return "redirect:" + authorization(request, false);
    }

    /**
     * Starts mobile OAuth inside the WebView session before the system browser is opened.
     *
     * <p>The response is deliberately a bounded, no-store URL rather than a redirect: following the
     * endpoint in the external browser would create the state in a different cookie jar. CSRF stays
     * enabled on this POST, and the ordinary callback remains the only token-exchange endpoint.
     */
    @PostMapping("/api/mobile/strava/authorize")
    @ResponseBody
    public ResponseEntity<Map<String, String>> mobileAuthorization(HttpServletRequest request) {
        if (!properties.enabled()) {
            return ResponseEntity.status(404).cacheControl(CacheControl.noStore()).build();
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(Map.of("authorizationUrl", authorization(request, true).toString()));
    }

    /**
     * Strava's return leg.
     *
     * <p>Three outcomes have to be told apart, because they need three different things from the
     * athlete. A refusal ({@code error=access_denied}) is a decision, not a fault — saying
     * "authorization invalid" for it is simply wrong. A partial grant is the subtle one: Strava
     * lets the athlete untick a permission and still sends us a usable code, so without checking
     * the returned {@code scope} we would store the tokens, start a sync, and surface an API 403 as
     * "sync failed" — an error about a machine, for something the person deliberately chose.
     */
    @GetMapping("/connections/strava/callback")
    public String callback(@RequestParam(required = false) String code,
            @RequestParam(required = false) String scope,
            @RequestParam(required = false) String error,
            @RequestParam(required = false) String state, HttpSession session, RedirectAttributes flash) {
        Object expected = session.getAttribute(OAUTH_STATE);
        if (!same(state, expected)) {
            // A forged callback must not consume a real authorization that is still in flight.
            log.warn("Strava callback rejected: code {}, state {}",
                    code == null ? "missing" : "present",
                    expected == null ? "absent from session" : "did not match");
            flash.addFlashAttribute("stravaErrorKey", "strava.oauth.invalid");
            return "redirect:" + CARD;
        }
        session.removeAttribute(OAUTH_STATE); // A matching state is single-use on every outcome.
        if (error != null) {
            log.info("Strava authorization refused by the athlete: {}", forLog(error));
            flash.addFlashAttribute("stravaErrorKey", "strava.oauth.denied");
            return "redirect:" + CARD;
        }
        if (code == null) {
            log.warn("Strava callback rejected: authorization code missing");
            flash.addFlashAttribute("stravaErrorKey", "strava.oauth.invalid");
            return "redirect:" + CARD;
        }
        if (!granted(scope, REQUIRED_SCOPE)) {
            log.warn("Strava granted scope '{}' does not include {}", forLog(scope), REQUIRED_SCOPE);
            flash.addFlashAttribute("stravaErrorKey", "strava.oauth.scope");
            return "redirect:" + CARD;
        }
        try {
            sync.connect(currentUser.get().id(), code);
            sync.requestManualSync(currentUser.get().id());
            flash.addFlashAttribute("stravaSuccessKey", "strava.connected");
        } catch (RuntimeException e) {
            // With the exception discarded, this branch was invisible: the athlete saw "could not
            // connect" and the logs said nothing at all, so a wrong client secret, a rejected
            // token exchange and a malformed encryption key were indistinguishable from outside.
            // The authorization code is deliberately not logged — it is a live credential.
            log.error("Strava token exchange failed", e);
            flash.addFlashAttribute("stravaErrorKey", "strava.oauth.failed");
        }
        return "redirect:" + CARD;
    }

    @PostMapping("/connections/strava/sync")
    public String synchronize(RedirectAttributes flash) {
        boolean started = sync.requestManualSync(currentUser.get().id());
        flash.addFlashAttribute(started ? "stravaSuccessKey" : "stravaErrorKey",
                started ? "strava.sync.started" : "strava.sync.limited");
        return "redirect:" + CARD;
    }

    @PostMapping("/connections/strava/disconnect")
    public String disconnect(RedirectAttributes flash) {
        sync.disconnect(currentUser.get().id());
        flash.addFlashAttribute("stravaSuccessKey", "strava.disconnected");
        return "redirect:" + CARD;
    }

    private URI authorization(HttpServletRequest request, boolean mobile) {
        String state = randomState();
        request.getSession().setAttribute(OAUTH_STATE, state);
        String callback = mobile ? mobileCallbackUrl(request) : callbackUrl(request);
        // The callback host must match Strava's configured authorization domain. Never log state,
        // authorization codes or tokens.
        log.info("Strava authorization starting, redirect_uri={}", callback);
        return UriComponentsBuilder.fromUriString(mobile
                        ? "https://www.strava.com/oauth/mobile/authorize"
                        : "https://www.strava.com/oauth/authorize")
                .queryParam("client_id", properties.clientId()).queryParam("redirect_uri", callback)
                .queryParam("response_type", "code").queryParam("approval_prompt", "auto")
                .queryParam("scope", REQUIRED_SCOPE).queryParam("state", state)
                .build().encode().toUri();
    }

    private String mobileCallbackUrl(HttpServletRequest request) {
        return UriComponentsBuilder.newInstance().scheme("hybrx").host(request.getServerName())
                .path(request.getContextPath()).path("/connections/strava/callback")
                .build().toUriString();
    }

    /**
     * The address Strava sends the athlete back to.
     *
     * <p>The port is set only when it is not the default for the scheme. {@code UriComponentsBuilder}
     * renders whatever port it is given, so behind Railway's TLS-terminating proxy — where
     * {@code getServerPort()} reports 443 — the old version asked Strava to redirect to
     * {@code https://host:443/…}. Strava matches the callback *domain*, so it would most likely
     * have been accepted; "most likely" is a poor property for the single click that connects an
     * account, and dropping the redundant port costs nothing.
     */
    private String callbackUrl(HttpServletRequest request) {
        // From the configured public origin when there is one, and from the request only when
        // there is not. Scheme and host of a request are what the Forwarded header says they are,
        // and two methods named callbackUrl in the same integration computed the same address from
        // two sources - the webhook registrar from app.public-base-url, this one from the request.
        // Security audit of September 2026, B-8. Not an account takeover (the endpoint is
        // authenticated and Strava checks the domain), just the one source of truth that already
        // existed, used.
        if (!publicBaseUrl.isEmpty()) {
            String base = publicBaseUrl.endsWith("/")
                    ? publicBaseUrl.substring(0, publicBaseUrl.length() - 1) : publicBaseUrl;
            return base + "/connections/strava/callback";
        }
        UriComponentsBuilder url = UriComponentsBuilder.newInstance()
                .scheme(request.getScheme()).host(request.getServerName());
        if (!isDefaultPort(request.getScheme(), request.getServerPort())) {
            url.port(request.getServerPort());
        }
        return url.path(request.getContextPath()).path("/connections/strava/callback")
                .build().toUriString();
    }

    /**
     * Makes a value that arrived in the query string safe to write into a log line.
     *
     * <p>Both values below come from a URL the caller controls, and the log is one line per event.
     * A newline in the middle of one therefore writes a second line that looks exactly like a real
     * log entry - somebody's forged "SECURITY - Successful login" sitting in the file next to the
     * genuine ones. Control characters out, length capped, and what remains is still enough to
     * diagnose the failure it was logged for.
     */
    private static String forLog(String value) {
        if (value == null) {
            return "none";
        }
        String flattened = value.replaceAll("\\p{Cntrl}", " ").strip();
        return flattened.length() > 120 ? flattened.substring(0, 120) + "…" : flattened;
    }

    private boolean isDefaultPort(String scheme, int port) {
        return ("https".equalsIgnoreCase(scheme) && port == 443)
                || ("http".equalsIgnoreCase(scheme) && port == 80)
                || port <= 0;
    }

    /**
     * Whether Strava's returned scope list contains the permission we need.
     *
     * <p>The list is comma-separated and its order is Strava's, not ours, so this compares entries
     * rather than searching the string — {@code contains("activity:read")} would happily match
     * {@code activity:read_all} and, worse, the reverse check would pass on a narrower grant than
     * the one we asked for.
     */
    private boolean granted(String scope, String required) {
        if (scope == null) {
            return false;
        }
        for (String entry : scope.split(",")) {
            if (entry.trim().equals(required)) {
                return true;
            }
        }
        return false;
    }

    private String randomState() {
        byte[] value = new byte[32];
        random.nextBytes(value);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }

    private boolean same(String received, Object expected) {
        return received != null && expected instanceof String expectedString
                && MessageDigest.isEqual(received.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                        expectedString.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
}
