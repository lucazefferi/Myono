package app.aicoach.security;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import app.aicoach.DatabaseIntegrationTestBase;
import app.aicoach.RequiresDocker;
import app.aicoach.common.ratelimit.RateLimiter;

/**
 * Security behaviour that must hold for every request, independent of any feature (spec §7.3–§7.5,
 * §13.4). These are blocking tests: a regression here is a security regression.
 */
@SpringBootTest
@AutoConfigureMockMvc
@RequiresDocker
class WebSecurityIT extends DatabaseIntegrationTestBase {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RateLimiter rateLimiter;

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

    @Test
    @DisplayName("the login page is public and carries the security headers")
    void loginPageIsPublicAndHardened() throws Exception {
        mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Security-Policy",
                        "default-src 'self'; script-src 'self'; style-src 'self'; "
                                + "img-src 'self' data:; connect-src 'self'; frame-ancestors 'none'; "
                                + "base-uri 'self'; form-action 'self'"))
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

    @Test
    @DisplayName("a POST without a CSRF token is rejected")
    void rejectsPostWithoutCsrfToken() throws Exception {
        mockMvc.perform(post("/register")
                        .param("email", "athlete@example.com")
                        .param("password", "correct horse battery")
                        .param("confirmPassword", "correct horse battery")
                        .param("displayName", "Athlete")
                        .param("privacyAccepted", "true")
                        .param("healthConsent", "true"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("the same POST succeeds once a valid CSRF token is present")
    void acceptsPostWithCsrfToken() throws Exception {
        mockMvc.perform(post("/register").with(csrf())
                        .param("email", "csrf-check@example.com")
                        .param("password", "correct horse battery")
                        .param("confirmPassword", "correct horse battery")
                        .param("displayName", "Athlete")
                        .param("privacyAccepted", "true")
                        .param("healthConsent", "true"))
                .andExpect(status().is3xxRedirection());
    }
}
