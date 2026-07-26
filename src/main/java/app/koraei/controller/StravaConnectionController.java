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
                .queryParam("scope", "activity:read_all").queryParam("state", state)
                .build().encode().toUri();
        return "redirect:" + authorization;
    }

    @GetMapping("/connections/strava/callback")
    public String callback(@RequestParam(required = false) String code,
            @RequestParam(required = false) String state, HttpSession session, RedirectAttributes flash) {
        Object expected = session.getAttribute(OAUTH_STATE);
        session.removeAttribute(OAUTH_STATE); // state is single-use, even on an invalid callback.
        if (code == null || !same(state, expected)) {
            flash.addFlashAttribute("stravaErrorKey", "strava.oauth.invalid");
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

    private String callbackUrl(HttpServletRequest request) {
        return UriComponentsBuilder.newInstance().scheme(request.getScheme()).host(request.getServerName())
                .port(request.getServerPort()).path(request.getContextPath())
                .path("/connections/strava/callback").build().toUriString();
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
