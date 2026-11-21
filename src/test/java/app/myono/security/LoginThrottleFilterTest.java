package app.myono.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import app.myono.util.ClientIpResolver;
import app.myono.util.RateLimiter;

import jakarta.servlet.FilterChain;

/**
 * What somebody sees when they mistype their password once too often.
 *
 * <p>The refusal itself was never in doubt — it is two counters and a boolean. What was wrong was
 * everything after it: the filter wrote one line of {@code text/plain}, so an athlete using the
 * application in Italian got an unstyled English sentence on a white page with no way back to the
 * form. It was reported as "I cannot sign in and it gives an error", which is exactly what it looks
 * like. Whoever reads that page is almost always the owner of the account having a bad morning.
 *
 * <p>So the two halves are tested separately here: the attempt is still refused, with the status and
 * the header a machine reads, and the browser is still given the sign-in page to draw.
 */
class LoginThrottleFilterTest {

    private RateLimiter rateLimiter;
    private FilterChain chain;
    private LoginThrottleFilter filter;

    @BeforeEach
    void setUp() {
        rateLimiter = mock(RateLimiter.class);
        chain = mock(FilterChain.class);
        ClientIpResolver ips = mock(ClientIpResolver.class);
        when(ips.resolve(any())).thenReturn("203.0.113.7");
        filter = new LoginThrottleFilter(rateLimiter, ips, 5, 30, new app.myono.security.SignInCheck(new app.myono.util.RateLimiter(), app.myono.security.Turnstiles.off()));
    }

    @Test
    @DisplayName("an attempt within the limits passes straight through")
    void anAllowedAttemptIsNotTouched() throws Exception {
        allow(true);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(loginPost(), response, chain);

        verify(chain).doFilter(any(), any());
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isNull();
    }

    @Test
    @DisplayName("a refused attempt is still refused, and says so where a machine looks")
    void aRefusedAttemptIsRefused() throws Exception {
        allow(false);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(loginPost(), response, chain);

        // Never reaches authentication: the point of doing this in a filter.
        verify(chain, never()).doFilter(any(), any());
        assertThat(response.getStatus()).isEqualTo(429);
        assertThat(response.getHeader("Retry-After"))
                .as("the window, in the one header a client will look for")
                .isEqualTo("60");
    }

    @Test
    @DisplayName("and the browser is given the sign-in page, not a line of English on white")
    void aRefusedAttemptRendersTheSignInPage() throws Exception {
        allow(false);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(loginPost(), response, chain);

        // Forwarded rather than redirected: a redirect would turn a 429 into a 302 and would have to
        // carry the reason in the URL, where it survives a bookmark into a warning about a minute
        // that has long passed.
        assertThat(response.getForwardedUrl()).isEqualTo("/login/throttled");
        assertThat(response.getContentAsString())
                .as("nothing is written by hand any more; the page is rendered by the view")
                .isEmpty();
    }

    @Test
    @DisplayName("every bucket is charged, even when the first one has already refused")
    void bothBucketsAreCharged() throws Exception {
        // Non-short-circuit on purpose: an attacker who trips the per-IP limit must go on consuming
        // tokens from the per-email one, or the second limit stops counting exactly when it matters.
        allow(true);
        when(rateLimiter.consume(startsWith("login:ip:"), anyLong(), any(Duration.class)))
                .thenReturn(RateLimiter.Answer.REFUSED);
        when(rateLimiter.consume(startsWith("login:ip-email:"), anyLong(), any(Duration.class)))
                .thenReturn(RateLimiter.Answer.ALLOWED);

        filter.doFilter(loginPost(), new MockHttpServletResponse(), chain);

        verify(rateLimiter).consume(startsWith("login:ip:"), anyLong(), any(Duration.class));
        verify(rateLimiter).consume(startsWith("login:ip-email:"), anyLong(), any(Duration.class));
        verify(rateLimiter).consume(startsWith("login:site:"), anyLong(), any(Duration.class));
        verify(rateLimiter).consume(startsWith("login:account:"), anyLong(), any(Duration.class));
    }

    /**
     * The shape a MockMvc request has: a request URI and an empty servlet path.
     *
     * <p>This is why the integration test has been failing. A real container sets the servlet path
     * to "/login"; {@code MockMvcRequestBuilders.post("/login")} leaves it empty and puts the path in
     * the request URI. The filter compared the servlet path, so under MockMvc it decided this was not
     * a login submission at all and waved every attempt through — the sixth included, which is the
     * one {@code RegistrationIT} asserts is refused.
     *
     * <p>The throttle was working in production the whole time. What was broken was the only test
     * that could have told us so.
     */
    @Test
    @DisplayName("a request the way MockMvc builds it is throttled too")
    void theServletPathIsNotTheOnlyShapeOfARequest() throws Exception {
        allow(false);
        MockHttpServletRequest asMockMvcBuildsIt = new MockHttpServletRequest("POST", "/login");
        asMockMvcBuildsIt.setServletPath("");
        asMockMvcBuildsIt.setParameter("username", "atleta@example.com");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(asMockMvcBuildsIt, response, chain);

        assertThat(response.getStatus()).isEqualTo(429);
        verify(chain, never()).doFilter(any(), any());
    }

    @Test
    @DisplayName("anything that is not a login submission is left alone")
    void onlyLoginPostsAreThrottled() throws Exception {
        allow(true);
        MockHttpServletRequest get = new MockHttpServletRequest("GET", "/login");
        get.setServletPath("/login");

        filter.doFilter(get, new MockHttpServletResponse(), chain);

        verify(chain).doFilter(any(), any());
        // Looking at the page is not an attempt: no login bucket is charged. The visit is counted in
        // its own, per network (ThePublicFormPagesAreCountedPerNetworkTest).
        verify(rateLimiter, never()).consume(startsWith("login:"), anyLong(), any(Duration.class));
    }

    private void allow(boolean allowed) {
        when(rateLimiter.consume(any(), anyLong(), any(Duration.class)))
                .thenReturn(allowed ? RateLimiter.Answer.ALLOWED : RateLimiter.Answer.FIRST_REFUSAL);
    }

    private static MockHttpServletRequest loginPost() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/login");
        request.setServletPath("/login");
        request.setParameter("username", "atleta@example.com");
        return request;
    }
}
