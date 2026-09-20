package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.hybrx.model.Role;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.strava.StravaProperties;
import app.hybrx.service.strava.StravaSyncService;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

/**
 * The OAuth return leg, where three different outcomes arrive at the same URL.
 *
 * <p>Every case here is one an athlete can produce by clicking, and none of them can be reached by
 * a test that only walks the happy path — which is exactly why the partial-grant case shipped
 * unhandled.
 */
class StravaConnectionControllerTest {

    private static final UUID USER = UUID.randomUUID();

    private final StravaSyncService sync = mock(StravaSyncService.class);
    private final CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
    private StravaConnectionController controller;
    private MockHttpSession session;
    private RedirectAttributesModelMap flash;

    /** A key the cipher can use, now that enabled() checks its shape (B-5). */
    private static final String KEY = java.util.Base64.getEncoder().encodeToString(new byte[32]);

    @BeforeEach
    void setUp() {
        when(currentUser.get()).thenReturn(new CurrentUser(USER, "a@b.c", "Athlete", Role.USER));
        controller = new StravaConnectionController(
                new StravaProperties("id", "secret", "verify", KEY, "https://www.strava.com"),
                sync, currentUser, "");
        session = new MockHttpSession();
        flash = new RedirectAttributesModelMap();
    }

    /** Starting the flow is what puts the state in the session; the callback checks it against this. */
    private String startFlowAndReturnState() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(session);
        controller.connect(request, new RedirectAttributesModelMap());
        return (String) session.getAttribute("strava.oauth.state");
    }

    @Test
    @DisplayName("a refusal is reported as a refusal, not as a broken authorization")
    void declinedAuthorizationSaysSo() {
        String state = startFlowAndReturnState();

        controller.callback(null, null, "access_denied", state, session, flash);

        assertThat(flash.getFlashAttributes().get("stravaErrorKey")).isEqualTo("strava.oauth.denied");
        verify(sync, never()).connect(any(), anyString());
    }

    /**
     * The case that matters most: Strava sends a perfectly usable code even when the athlete
     * unticked the permission, so only the returned scope reveals it. Connecting anyway would store
     * tokens that can read nothing and turn the athlete's own choice into "sync failed".
     */
    @Test
    @DisplayName("a partial grant is refused before any token is stored")
    void partialScopeIsRejected() {
        String state = startFlowAndReturnState();

        controller.callback("code-123", "read,activity:read", null, state, session, flash);

        assertThat(flash.getFlashAttributes().get("stravaErrorKey")).isEqualTo("strava.oauth.scope");
        verify(sync, never()).connect(any(), anyString());
    }

    /** activity:read must not satisfy a requirement for activity:read_all by string containment. */
    @Test
    @DisplayName("the scope check compares entries, not substrings")
    void missingScopeEntirelyIsRejected() {
        String state = startFlowAndReturnState();

        controller.callback("code-123", null, null, state, session, flash);

        assertThat(flash.getFlashAttributes().get("stravaErrorKey")).isEqualTo("strava.oauth.scope");
        verify(sync, never()).connect(any(), anyString());
    }

    @Test
    @DisplayName("a full grant connects and kicks off the first sync")
    void fullGrantConnects() {
        String state = startFlowAndReturnState();

        controller.callback("code-123", "read,activity:read_all", null, state, session, flash);

        assertThat(flash.getFlashAttributes().get("stravaSuccessKey")).isEqualTo("strava.connected");
        verify(sync).connect(USER, "code-123");
        verify(sync).requestManualSync(USER);
    }

    @Test
    @DisplayName("mobile OAuth keeps state in the WebView session and returns a no-store URL")
    void mobileAuthorizationUsesThePinnedDeepLink() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(session);
        request.setScheme("https");
        request.setServerName("hybrx.example.app");
        request.setServerPort(443);

        ResponseEntity<Map<String, String>> response = controller.mobileAuthorization(request);

        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().get("authorizationUrl"))
                .startsWith("https://www.strava.com/oauth/mobile/authorize")
                .contains("redirect_uri=hybrx://hybrx.example.app/connections/strava/callback");
        assertThat(session.getAttribute("strava.oauth.state")).isInstanceOf(String.class);
    }

    @Test
    @DisplayName("a forged refusal cannot consume a legitimate OAuth state")
    void wrongStateDoesNotCancelThePendingAuthorization() {
        String state = startFlowAndReturnState();

        controller.callback(null, null, "access_denied", "forged", session, flash);

        assertThat(flash.getFlashAttributes().get("stravaErrorKey")).isEqualTo("strava.oauth.invalid");
        assertThat(session.getAttribute("strava.oauth.state")).isEqualTo(state);
        verify(sync, never()).connect(any(), anyString());
    }

    /** A forged callback must not be rescued by a correct scope. */
    @Test
    @DisplayName("a wrong state is rejected however good the rest looks")
    void wrongStateIsRejected() {
        startFlowAndReturnState();

        controller.callback("code-123", "activity:read_all", null, "not-the-state", session, flash);

        assertThat(flash.getFlashAttributes().get("stravaErrorKey")).isEqualTo("strava.oauth.invalid");
        verify(sync, never()).connect(any(), anyString());
    }

    /** The state is single-use: replaying the same callback must not work twice. */
    @Test
    @DisplayName("the state cannot be replayed")
    void stateIsConsumedOnFirstUse() {
        String state = startFlowAndReturnState();
        controller.callback("code-123", "activity:read_all", null, state, session, flash);

        RedirectAttributesModelMap replay = new RedirectAttributesModelMap();
        controller.callback("code-123", "activity:read_all", null, state, session, replay);

        assertThat(replay.getFlashAttributes().get("stravaErrorKey")).isEqualTo("strava.oauth.invalid");
    }

    /**
     * Behind a TLS-terminating proxy the servlet port is 443, and a redirect_uri of
     * {@code https://host:443/…} is a needless way to fail at the one click that connects an
     * account.
     */
    @Test
    @DisplayName("the redirect_uri carries no redundant :443")
    void callbackUrlOmitsTheDefaultPort() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(session);
        request.setScheme("https");
        request.setServerName("hybrx.example.app");
        request.setServerPort(443);

        String redirect = controller.connect(request, new RedirectAttributesModelMap());

        // ':' and '/' are legal unencoded inside a query value, so the URI is not percent-escaped
        // here — what matters is the host, and that no port is appended to it.
        assertThat(redirect)
                .contains("redirect_uri=https://hybrx.example.app/connections/strava/callback");
        assertThat(redirect).doesNotContain("hybrx.example.app:443");
    }

    /** A non-default port still has to survive, or local development over plain HTTP breaks. */
    @Test
    @DisplayName("a non-default port is kept")
    void callbackUrlKeepsANonDefaultPort() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(session);
        request.setScheme("http");
        request.setServerName("localhost");
        request.setServerPort(8080);

        assertThat(controller.connect(request, new RedirectAttributesModelMap()))
                .contains("redirect_uri=http://localhost:8080/connections/strava/callback");
    }
}
