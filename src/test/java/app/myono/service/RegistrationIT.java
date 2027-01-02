package app.myono.service;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.model.UserAccount;
import app.myono.repository.UserAccountRepository;
import app.myono.util.RateLimiter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

/** End-to-end coverage of registration and login (RF-01, RF-02, spec §13.3). */
@SpringBootTest
@AutoConfigureMockMvc
@RequiresDocker
class RegistrationIT extends DatabaseIntegrationTestBase {

    private static final String GOOD_PASSWORD = "correct horse battery staple";
    private static final String ADULT_BIRTH_DATE = "1990-01-01";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserAccountRepository users;

    @Autowired
    private RateLimiter rateLimiter;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void resetState() {
        users.deleteAll();
        rateLimiter.reset();
    }

    @Test
    @DisplayName("a valid signup creates the account and redirects to login")
    void happyPath() throws Exception {
        mockMvc.perform(registration("athlete@example.com"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?registered"));

        assertThat(users.existsByEmailIgnoreCase("athlete@example.com")).isTrue();
    }

    /** Scan S-034: il consenso dice a quale testo è stato dato, non solo quando. */
    @Test
    @DisplayName("the account records which version of the privacy notice was accepted")
    void recordsTheAcceptedPolicyVersion() throws Exception {
        mockMvc.perform(registration("consent@example.com"));

        assertThat(jdbc.queryForObject(
                "SELECT consented_policy_version FROM users WHERE email = 'consent@example.com'",
                String.class)).isEqualTo(UserAccount.POLICY_VERSION);
    }

    @Test
    @DisplayName("the email is stored normalized, so casing cannot create a second account")
    void normalizesEmail() throws Exception {
        mockMvc.perform(registration("Mario.Rossi@Example.COM"));

        assertThat(users.findByEmailIgnoreCase("mario.rossi@example.com"))
                .isPresent()
                .hasValueSatisfying(account ->
                        assertThat(account.getEmail()).isEqualTo("mario.rossi@example.com"));
    }

    @Test
    @DisplayName("signing up with an existing email reads exactly like a new account, and creates none")
    void doesNotLeakExistingAccounts() throws Exception {
        mockMvc.perform(registration("taken@example.com"));
        String hashBefore = users.findByEmailIgnoreCase("taken@example.com").orElseThrow().getPasswordHash();

        // The same redirect and the same message as a new address: a failure after a valid form
        // says the address is here, whatever its wording (spec §7.2, scan S-026).
        mockMvc.perform(registration("taken@example.com"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?registered"));

        assertThat(users.count()).isEqualTo(1);
        assertThat(users.findByEmailIgnoreCase("taken@example.com").orElseThrow().getPasswordHash())
                .isEqualTo(hashBefore);
    }

    @Test
    @DisplayName("a password from the common list is rejected")
    void rejectsCommonPassword() throws Exception {
        mockMvc.perform(post("/register").with(csrf())
                        .param("email", "weak@example.com")
                        .param("confirmEmail", "weak@example.com")
                        .param("password", "password123")
                        .param("confirmPassword", "password123")
                        .param("displayName", "Athlete")
                        .param("birthDate", ADULT_BIRTH_DATE)
                        .param("privacyAccepted", "true")
                        .param("healthConsent", "true").param("aiConsent", "true"))
                .andExpect(model().attribute("errorKey", "password.too-common"));

        assertThat(users.count()).isZero();
    }

    @Test
    @DisplayName("registration without the health-data consent is refused")
    void requiresHealthConsent() throws Exception {
        // GDPR art. 9: no explicit consent, no processing - so no account either.
        mockMvc.perform(post("/register").with(csrf())
                        .param("email", "noconsent@example.com")
                        .param("confirmEmail", "noconsent@example.com")
                        .param("password", GOOD_PASSWORD)
                        .param("confirmPassword", GOOD_PASSWORD)
                        .param("displayName", "Athlete")
                        .param("birthDate", ADULT_BIRTH_DATE)
                        .param("privacyAccepted", "true")
                        .param("healthConsent", "false").param("aiConsent", "true"))
                .andExpect(status().isOk());

        assertThat(users.count()).isZero();
    }

    @Test
    @DisplayName("freshly registered users remain pending until they are activated")
    void loginWaitsForActivationAfterRegistration() throws Exception {
        mockMvc.perform(registration("login@example.com"));

        mockMvc.perform(formLogin("/login").user("login@example.com").password(GOOD_PASSWORD))
                .andExpect(refusedWith("login.pending"));

        mockMvc.perform(formLogin("/login").user("login@example.com").password("wrong password here"))
                .andExpect(refusedWith("login.error"));
    }

    /**
     * Un account sospeso legge che è sospeso, e solo con la password giusta (taglio 10, D3, 27/09): sulla catena
     * vera, dalla riga del database allo stato del principal, al provider di Spring, al gestore. Prima leggeva
     * «non è ancora stato attivato … ti contattiamo a breve». E il limite dei tentativi si consuma in tutti e due
     * i casi, come per ogni accesso sbagliato.
     */
    @Test
    @DisplayName("a suspended account is told so with the right password, and nothing with a wrong one")
    void aSuspendedAccountIsToldSo() throws Exception {
        mockMvc.perform(registration("sospesa@example.com"));
        jdbc.update("UPDATE users SET account_status = 'SUSPENDED' WHERE email = 'sospesa@example.com'");

        mockMvc.perform(formLogin("/login").user("sospesa@example.com").password(GOOD_PASSWORD))
                .andExpect(refusedWith("login.suspended"));
        mockMvc.perform(formLogin("/login").user("sospesa@example.com").password("wrong password here"))
                .andExpect(refusedWith("login.error"));
        for (int attempt = 3; attempt <= 5; attempt++) {
            mockMvc.perform(formLogin("/login").user("sospesa@example.com").password(GOOD_PASSWORD));
        }
        mockMvc.perform(formLogin("/login").user("sospesa@example.com").password(GOOD_PASSWORD))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("the sixth failed login in a minute is throttled")
    void throttlesRepeatedLoginFailures() throws Exception {
        mockMvc.perform(registration("bruteforce@example.com"));

        // Five attempts are allowed per (IP, email) each minute (spec §7.2).
        for (int attempt = 1; attempt <= 5; attempt++) {
            mockMvc.perform(formLogin("/login").user("bruteforce@example.com").password("guess " + attempt))
                    .andExpect(refusedWith("login.error"));
        }

        mockMvc.perform(formLogin("/login").user("bruteforce@example.com").password("guess 6"))
                .andExpect(status().isTooManyRequests());
    }

    /**
     * A refused sign-in as it is answered since 14/11: the refused POST forwarded to be drawn again, with the sentence
     * in a request attribute, and no session.
     */
    private static org.springframework.test.web.servlet.ResultMatcher refusedWith(String notice) {
        return result -> {
            org.springframework.test.web.servlet.result.MockMvcResultMatchers
                    .forwardedUrl(app.myono.security.FailedLoginHandler.REFUSED_VIEW).match(result);
            assertThat(result.getRequest().getAttribute(app.myono.security.FailedLoginHandler.NOTICE))
                    .isEqualTo(notice);
            assertThat(result.getRequest().getSession(false)).as("nessuna sessione per un rifiuto").isNull();
        };
    }

    /** Builds a well-formed registration request for the given email. */
    private AbstractMockHttpServletRequestBuilder<?> registration(String email) {
        return post("/register").with(csrf())
                .param("email", email)
                .param("confirmEmail", email)
                .param("password", GOOD_PASSWORD)
                .param("confirmPassword", GOOD_PASSWORD)
                .param("displayName", "Test Athlete")
                .param("birthDate", ADULT_BIRTH_DATE)
                .param("privacyAccepted", "true")
                .param("healthConsent", "true").param("aiConsent", "true");
    }
}
