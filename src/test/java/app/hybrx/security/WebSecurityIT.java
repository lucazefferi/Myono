package app.hybrx.security;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.RequiresDocker;
import app.hybrx.repository.UserAccountRepository;
import app.hybrx.util.RateLimiter;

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

    @Autowired
    private org.springframework.security.core.session.SessionRegistry sessions;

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
     * A refused anonymous request to a protected page creates no session (scan, giro 4, S-192).
     *
     * <p>The default request cache saved the refused request - every parameter of it - in a new
     * session, to send the athlete back after signing in. Sessions live in memory for thirty minutes
     * with no ceiling: a GET with nine hundred short parameters weighed over 100 KB of heap, and
     * some twelve thousand anonymous requests filled the production heap and stopped the process. And
     * nothing ever followed it: every sign-in goes to the dashboard. So nothing is saved.
     *
     * <p>The sign-in and registration pages still open a small session of a fixed size for their CSRF
     * token - about 2.5 KB, measured in round 5 (S-202): that one is the form's, not the request's.
     */
    @Test
    @DisplayName("a refused anonymous request creates no session")
    void aRefusedRequestKeepsNothingOnTheServer() throws Exception {
        var result = mockMvc.perform(get("/dashboard").param("a", "1").param("b", "2"))
                .andExpect(status().is3xxRedirection())
                .andReturn();

        org.assertj.core.api.Assertions.assertThat(result.getRequest().getSession(false))
                .as("no session for an anonymous visitor who was refused").isNull();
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

    /**
     * And what the browser keeps of the site goes with the session (scan S-121): htmx used to save
     * whole pages of the athlete in localStorage, and they outlived the logout. HTTPS, as behind the
     * edge - the header is written on secure requests only.
     */
    @Test
    @DisplayName("signing out clears the site's storage in the browser")
    void logoutClearsTheSiteStorage() throws Exception {
        mockMvc.perform(post("/logout").with(csrf()).secure(true))
                .andExpect(header().string("Clear-Site-Data", "\"storage\""));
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
     * Le immagini della pagina sono pubbliche, e non e' pulizia estetica.
     *
     * <p>Il difetto originale, trovato accedendo e non leggendo la configurazione: il foglio di stile
     * disegnava l'illustrazione di fondo anche sulla pagina di accesso. Lasciata dietro
     * all'autenticazione, quella richiesta veniva rimandata a /login e Spring Security se la ricordava
     * come <em>saved request</em> — quindi la prima cosa che un atleta vedeva dopo aver scritto la
     * password era il file grezzo, a {@code /img/arena-dark.svg?continue}.
     *
     * <p><b>L'illustrazione non c'e' piu'</b> - fondo a tinta unita - ma la regola vale per qualunque
     * immagine il telaio disegni prima dell'accesso, e il marchio e' esattamente una di quelle. La
     * prova cambia file e non oggetto: se domani qualcuno chiudesse /img dietro l'autenticazione, il
     * telaio della pagina di accesso chiederebbe un'immagine che non ha. (La richiesta salvata che
     * portava l'atleta sul file grezzo non c'e' piu' dal giro 4, S-192.)
     *
     * <p>Non c'e' niente da proteggere in questi file: viaggiano dentro il jar e sono uguali per
     * tutti. Le immagini caricate dagli atleti sono un'altra cosa e non rientrano in questa regola -
     * le serve un controller suo, che controlla il proprietario.
     */
    @Test
    @DisplayName("le immagini del telaio sono pubbliche, cosi' non diventano la pagina su cui si atterra")
    void frameImagesArePublic() throws Exception {
        mockMvc.perform(get("/img/hybrx-mark-principale.png")).andExpect(status().isOk());
        mockMvc.perform(get("/img/hybrx-logo.svg")).andExpect(status().isOk());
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

    /**
     * Una sessione scaduta dal registro - la quarta sessione, il cambio della password, l'account cancellato
     * da un altro dispositivo - risponde come una sessione che non c'è più (verifiche del taglio 9, 27/09).
     *
     * <p><b>Prima</b> {@code maximumSessions(3)} non aveva una strategia sua, e Spring rispondeva 200 con la sua
     * frase inglese in testo semplice, «This session has been expired (possibly due to multiple concurrent logins
     * being attempted as the same user).»: l'altro dispositivo la leggeva al primo tocco dopo la cancellazione, e
     * il telefono, sull'API, riceveva un esito positivo per una richiesta che non aveva fatto niente.
     */
    @Test
    @DisplayName("una sessione scaduta: la pagina va a /login?expired")
    void anExpiredSessionGoesToSignIn() throws Exception {
        mockMvc.perform(get("/dashboard").session(anExpiredSession()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?expired"));
    }

    @Test
    @DisplayName("una sessione scaduta: l'API risponde 401, con il codice che lo script legge")
    void anExpiredSessionIsA401OnTheApi() throws Exception {
        mockMvc.perform(post("/api/health/context").session(anExpiredSession()).with(csrf()))
                .andExpect(status().isUnauthorized())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .jsonPath("$.code").value("SESSION"));
    }

    @Test
    @DisplayName("una sessione scaduta: una richiesta htmx riceve HX-Redirect, non la pagina d'accesso nel bersaglio")
    void anExpiredSessionRedirectsHtmx() throws Exception {
        mockMvc.perform(get("/dashboard").header("HX-Request", "true").session(anExpiredSession()))
                .andExpect(status().isNoContent())
                .andExpect(header().string("HX-Redirect", "/login?expired"));
    }

    /** Una sessione che il registro ha chiuso, come la chiude il limite di tre o il cambio della password. */
    private org.springframework.mock.web.MockHttpSession anExpiredSession() {
        var session = new org.springframework.mock.web.MockHttpSession(null, "scaduta-" + java.util.UUID.randomUUID());
        sessions.registerNewSession(session.getId(), "un-altro-dispositivo");
        sessions.getSessionInformation(session.getId()).expireNow();
        return session;
    }
}
