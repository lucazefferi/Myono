package app.koraei.controller;

import app.koraei.security.CurrentUserProvider;
import app.koraei.service.strava.StravaProperties;
import app.koraei.service.strava.StravaSyncService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.net.URI;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.util.UriComponentsBuilder;

/** Browser endpoints for the user-owned OAuth connection. */
@Controller
public class StravaConnectionController {

    private static final String OAUTH_STATE = "strava.oauth.state";

    /**
     * Where every one of these actions returns to.
     *
     * <p>It used to be {@code /import}, a page nothing in the interface links to: pressing
     * "Connect" from the dashboard left the athlete on a bare page with no way back except the
     * logo. The dashboard is the application, so the card is there and so is the answer; the
     * fragment scrolls the athlete straight back to the button they pressed.
     */
    private static final String CARD = "/dashboard#strava-card";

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

    public StravaConnectionController(StravaProperties properties, StravaSyncService sync,
            CurrentUserProvider currentUser) {
        this.properties = properties;
        this.sync = sync;
        this.currentUser = currentUser;
    }

    @GetMapping("/connections/strava/connect")
    public String connect(HttpServletRequest request, RedirectAttributes flash) {
        if (!properties.enabled()) {
            flash.addFlashAttribute("stravaErrorKey", "strava.disabled");
            return "redirect:" + CARD;
        }
        String state = randomState();
        request.getSession().setAttribute(OAUTH_STATE, state);
        String callback = callbackUrl(request);
        URI authorization = UriComponentsBuilder.fromUriString("https://www.strava.com/oauth/authorize")
                .queryParam("client_id", properties.clientId()).queryParam("redirect_uri", callback)
                .queryParam("response_type", "code").queryParam("approval_prompt", "auto")
                .queryParam("scope", REQUIRED_SCOPE).queryParam("state", state)
                .build().encode().toUri();
        return "redirect:" + authorization;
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
        session.removeAttribute(OAUTH_STATE); // state is single-use, even on an invalid callback.
        if (error != null) {
            flash.addFlashAttribute("stravaErrorKey", "strava.oauth.denied");
            return "redirect:" + CARD;
        }
        if (code == null || !same(state, expected)) {
            flash.addFlashAttribute("stravaErrorKey", "strava.oauth.invalid");
            return "redirect:" + CARD;
        }
        if (!granted(scope, REQUIRED_SCOPE)) {
            flash.addFlashAttribute("stravaErrorKey", "strava.oauth.scope");
            return "redirect:" + CARD;
        }
        try {
            sync.connect(currentUser.get().id(), code);
            sync.requestManualSync(currentUser.get().id());
            flash.addFlashAttribute("stravaSuccessKey", "strava.connected");
        } catch (RuntimeException e) {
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
        UriComponentsBuilder url = UriComponentsBuilder.newInstance()
                .scheme(request.getScheme()).host(request.getServerName());
        if (!isDefaultPort(request.getScheme(), request.getServerPort())) {
            url.port(request.getServerPort());
        }
        return url.path(request.getContextPath()).path("/connections/strava/callback")
                .build().toUriString();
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
