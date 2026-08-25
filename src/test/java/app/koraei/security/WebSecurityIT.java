package app.koraei.security;

import app.koraei.DatabaseIntegrationTestBase;
import app.koraei.RequiresDocker;
import app.koraei.repository.UserAccountRepository;
import app.koraei.util.RateLimiter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Security behaviour that must hold for every request, independent of any feature (spec §7.3–§7.5,
 * §13.4). These are blocking tests: a regression here is a security regression.
 */
@SpringBootTest
@AutoConfigureMockMvc
@RequiresDocker
class WebSecurityIT extends DatabaseIntegrationTestBase {

    private static final String ADULT_BIRTH_DATE = "1990-01-01";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RateLimiter rateLimiter;

    @Autowired
    private UserAccountRepository userAccounts;

    @BeforeEach
    void resetRateLimits() {
        // Buckets are process-wide; without this, tests would interfere with each other depending
        // on execution order.
        rateLimiter.reset();
    }

    @Test
    @DisplayName("protected pages redirect anonymous visitors to the login page")
    void deniesAnonymousAccess() throws Exception {
        mockMvc.perform(get("/dashboard"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
    }

    /**
     * The vetrina, which is the reason anybody reaches the sign-in form at all.
     *
     * <p>It was authenticated once — "/" was the dashboard — and the consequence was that somebody
     * who had never signed up met a password box and nothing else. If this ever goes back to a
     * redirect, the public page still exists and is simply unreachable.
     */
    @Test
    @DisplayName("the public landing page is served to anonymous visitors")
    void theLandingPageIsPublic() throws Exception {
        mockMvc.perform(get("/")).andExpect(status().isOk());
    }

    /**
     * Signing out lands on the public page, not on the sign-in form.
     *
     * <p>Somebody pressing "esci" is not trying to get back in — if they were, they would not have
     * pressed it — and answering with a password box is the one page that does not answer what was
     * just asked. The confirmation rides on the parameter, which the vetrina renders as a line above
     * the opening; without it, signing out would be silent.
     */
    @Test
    @DisplayName("signing out goes to the public page, with something to read")
    void logoutReturnsToTheLandingPage() throws Exception {
        mockMvc.perform(post("/logout").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/?loggedOut"));
    }

    @Test
    @DisplayName("the login page is public and carries the security headers")
    void loginPageIsPublicAndHardened() throws Exception {
        mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Security-Policy",
                        "default-src 'self'; script-src 'self'; style-src 'self'; "
                                + "img-src 'self' data:; connect-src 'self'; object-src 'none'; "
                                + "frame-ancestors 'none'; base-uri 'self'; form-action 'self'"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Permissions-Policy", "microphone=(self), geolocation=(), camera=()"));
    }

    @Test
    @DisplayName("the CSP allows no unsafe-inline: templates must not carry inline scripts or styles")
    void contentSecurityPolicyForbidsInlineCode() throws Exception {
        mockMvc.perform(get("/login"))
                .andExpect(header().string("Content-Security-Policy",
                        org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("unsafe-inline"))));
    }

    /**
     * The background artwork is public, and this is not cosmetic housekeeping.
     *
     * <p>The stylesheet paints it on the sign-in page too. Left authenticated, that request was
     * redirected to /login and Spring Security remembered it as the <em>saved request</em> — so the
     * first thing an athlete saw after typing their password was the raw SVG file, at
     * {@code /img/arena-dark.svg?continue}. Found by logging in, not by reading the config.
     *
     * <p>There is nothing in these files to protect: they ship inside the jar and are the same for
     * everybody. Uploaded images are a different matter and are not covered by this rule — they are
     * served by their own controller, which checks the owner.
     */
    @Test
    @DisplayName("the background artwork is public, so it never becomes the page you land on")
    void backgroundArtworkIsPublic() throws Exception {
        mockMvc.perform(get("/img/arena-dark.svg")).andExpect(status().isOk());
        mockMvc.perform(get("/img/arena-light.svg")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("a POST without a CSRF token is rejected before registration")
    void rejectsPostWithoutCsrfToken() throws Exception {
        String email = "csrf-rejected@example.com";

        mockMvc.perform(post("/register")
                        .param("email", email)
                        .param("password", "correct horse battery")
                        .param("confirmPassword", "correct horse battery")
                        .param("displayName", "Athlete")
                        .param("birthDate", ADULT_BIRTH_DATE)
                        .param("privacyAccepted", "true")
                        .param("healthConsent", "true"))
                // Anonymous access-denied responses deliberately go to a fresh form rather than a
                // dead-end 403. The important property is that the request is rejected by CSRF and
                // never reaches successful registration.
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?expired"));

        assertThat(userAccounts.existsByEmailIgnoreCase(email)).isFalse();
    }

    @Test
    @DisplayName("the same POST succeeds once a valid CSRF token is present")
    void acceptsPostWithCsrfToken() throws Exception {
        mockMvc.perform(post("/register").with(csrf())
                        .param("email", "csrf-check@example.com")
                        .param("password", "correct horse battery")
                        .param("confirmPassword", "correct horse battery")
                        .param("displayName", "Athlete")
                        .param("birthDate", ADULT_BIRTH_DATE)
                        .param("privacyAccepted", "true")
                        .param("healthConsent", "true"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }
}
