package app.myono.security;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.repository.UserAccountRepository;
import app.myono.util.RateLimiter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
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
    private org.springframework.jdbc.core.JdbcTemplate jdbc;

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
                // Relative since Spring Security 7 (18/10): it was http://localhost/login, the same page.
                .andExpect(redirectedUrl("/login"));
    }

    @Autowired
    @org.springframework.beans.factory.annotation.Qualifier("requestMappingHandlerMapping")
    private org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping handlers;

    /**
     * Ogni pagina che l'applicazione serve con un {@code GET}, chiesta da chi non ha fatto l'accesso: o è nella
     * lista di {@code PUBLIC_PAGES}, o rimanda all'accesso (verifica delle prove del taglio 10, S9). La lista era
     * provata sul sorgente, e un secondo {@code .requestMatchers("/memory/**").permitAll()} accanto a lei restava
     * verde su tutta la suite: le note di tutti aperte a chiunque. Qui la domanda è fatta alla catena vera, una
     * pagina per volta, con le variabili del percorso riempite: il cancello viene prima del controller.
     */
    @Test
    @DisplayName("ogni GET fuori dalla lista pubblica, da anonimi, rimanda all'accesso")
    void everyPageOffTheListAsksForTheSignIn() throws Exception {
        org.springframework.util.AntPathMatcher paths = new org.springframework.util.AntPathMatcher();
        java.util.Set<String> asked = new java.util.TreeSet<>();
        handlers.getHandlerMethods().forEach((info, method) -> {
            boolean get = info.getMethodsCondition().getMethods().isEmpty()
                    || info.getMethodsCondition().getMethods().contains(
                            org.springframework.web.bind.annotation.RequestMethod.GET);
            if (get && info.getPathPatternsCondition() != null) {
                for (String pattern : info.getPathPatternsCondition().getPatternValues()) {
                    String path = pattern.replaceAll("\\{[^/]*}", "1");
                    if (app.myono.config.SecurityConfig.PUBLIC_PAGES.stream().noneMatch(open -> paths.match(open, path))) {
                        asked.add(path);
                    }
                }
            }
        });
        // Un pavimento, non il numero: le pagine si aggiungono (quaranta il 02/10), e la prova vale per tutte.
        assertThat(asked).as("le pagine chieste").hasSizeGreaterThan(30).contains("/memory", "/dashboard");
        for (String path : asked) {
            var answer = mockMvc.perform(get(path)).andReturn().getResponse();
            boolean toSignIn = answer.getStatus() == 302 && String.valueOf(answer.getRedirectedUrl()).endsWith("/login");
            boolean refused = answer.getStatus() == 401 || answer.getStatus() == 403;
            assertThat(toSignIn || refused).as("GET " + path + " da anonimi: " + answer.getStatus() + " "
                    + answer.getRedirectedUrl()).isTrue();
        }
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
     * <p>Since 14/11 nobody who has not signed in has a session at all - the CSRF token is in a cookie
     * ({@code FormTokens}); {@code ASessionOpensOnlyWhereItIsCountedIT} counts them on the real Tomcat.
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
     * Il file che lascia all'app iPhone la password del sito (§92, 22/11) si legge senza accesso, ed è JSON.
     *
     * <p>Apple lo chiede senza credenziali: dietro l'accesso tornerebbe un rimando alla pagina di accesso, e iOS non
     * proporrebbe mai la password dentro l'app, senza un errore da nessuna parte. L'elenco di {@code PublicPathsTest} dice
     * che il percorso è aperto; questa prova lo chiede alla catena vera.
     */
    @Test
    @DisplayName("il file per le password dell'app iPhone si legge senza accesso, ed è JSON")
    void theAppleAssociationIsPublic() throws Exception {
        mockMvc.perform(get("/.well-known/apple-app-site-association"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .contentTypeCompatibleWith(org.springframework.http.MediaType.APPLICATION_JSON))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.webcredentials.apps[0]").value("X83GFRVSRX.app.myono.mobile"));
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

    /** The phone stops getting the athlete's notifications even when the session had already expired (security audit, 25/12). */
    @Test
    @DisplayName("signing out after the session has expired still takes the phone off the notifications")
    void logoutWithoutASessionForgetsThePhone() throws Exception {
        java.util.UUID athlete = app.myono.ItUsers.insert(jdbc, "esci-scaduta");
        String token = "a1".repeat(32);
        jdbc.update("INSERT INTO push_devices (id, user_id, platform, token) VALUES (?, ?, 'APNS', ?)",
                java.util.UUID.randomUUID(), athlete, token);
        String left = "SELECT count(*) FROM push_devices WHERE token = ?";

        mockMvc.perform(post("/logout").param("pushToken", token));
        assertThat(jdbc.queryForObject(left, Integer.class, token)).as("without the CSRF token nothing goes").isEqualTo(1);

        mockMvc.perform(post("/logout").param("pushToken", token).with(csrf())).andExpect(redirectedUrl("/?loggedOut"));
        assertThat(jdbc.queryForObject(left, Integer.class, token)).isZero();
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
        // Dal 21/11 la politica della pagina d'accesso apre a Cloudflare Turnstile, e a nient'altro (SignInCheck).
        mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Security-Policy",
                        "default-src 'self'; script-src 'self' https://challenges.cloudflare.com; style-src 'self'; "
                                + "img-src 'self' data:; media-src 'self' blob:; connect-src 'self'; object-src 'none'; "
                                + "frame-ancestors 'none'; base-uri 'self'; form-action 'self'; "
                                + "frame-src https://challenges.cloudflare.com"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Permissions-Policy", "microphone=(self), geolocation=(), camera=(self)"));
    }

    /**
     * La posizione solo alla corsa dal vivo (10/10), sulla catena vera: uno scrittore accanto a quello di Spring non
     * avrebbe scritto niente, e la corsa sarebbe uscita con {@code geolocation=()} (revisione di sicurezza del lotto 1).
     * Il rimando all'accesso porta la regola del suo indirizzo: non ha un documento, e conta che l'intestazione sia una.
     */
    @Test
    @DisplayName("the live run's address may ask for the location, and every response carries one policy only")
    void onlyTheRunMayAskForTheLocation() throws Exception {
        var run = mockMvc.perform(get("/allenamento/corsa").param("sport", "TRAIL")).andReturn().getResponse();
        assertThat(run.getHeaders("Permissions-Policy")).containsExactly("geolocation=(self), microphone=(), camera=()");
        var login = mockMvc.perform(get("/login")).andReturn().getResponse();
        assertThat(login.getHeaders("Permissions-Policy")).containsExactly("microphone=(self), geolocation=(), camera=(self)");
        var choice = mockMvc.perform(get("/allenamento")).andReturn().getResponse();
        assertThat(choice.getHeaders("Permissions-Policy")).containsExactly("microphone=(self), geolocation=(), camera=(self)");
    }

    /**
     * La registrazione apre la CSP a Cloudflare Turnstile (21/11), sulla catena vera: con l'intestazione di Spring ancora
     * registrata, lo scrittore che sceglie dal percorso non avrebbe scritto niente, e il widget non si sarebbe caricato
     * senza un errore a schermo. Una politica sola per risposta. Dal 21/11 sera anche l'accesso, dove il widget compare
     * oltre i dieci tentativi della rete; la vetrina resta quella di sempre.
     */
    @Test
    @DisplayName("the sign-up and sign-in pages open the CSP to Cloudflare's check, and only they; one policy per response")
    void onlyTheEntranceOpensTheCspToTheCheck() throws Exception {
        var register = mockMvc.perform(get("/register")).andReturn().getResponse();
        assertThat(register.getHeaders("Content-Security-Policy")).singleElement().satisfies(policy -> assertThat(policy)
                .contains("script-src 'self' https://challenges.cloudflare.com;")
                .endsWith("; frame-src https://challenges.cloudflare.com")
                .doesNotContain("unsafe-inline"));
        var login = mockMvc.perform(get("/login")).andReturn().getResponse();
        assertThat(login.getHeaders("Content-Security-Policy")).singleElement()
                .satisfies(policy -> assertThat(policy).endsWith("; frame-src https://challenges.cloudflare.com"));
        var landing = mockMvc.perform(get("/")).andReturn().getResponse();
        assertThat(landing.getHeaders("Content-Security-Policy")).singleElement()
                .satisfies(policy -> assertThat(policy).doesNotContain("cloudflare"));
    }

    /**
     * Chi è già entrato e apre l'accesso o la registrazione va alla Home (21/11), sulla catena vera: il collegamento lo
     * riconosce Spring Security, non la prova.
     */
    @Test
    @DisplayName("a signed-in athlete opening the sign-in or the sign-up page is sent to the Home")
    void whoIsInIsSentHome() throws Exception {
        java.util.UUID id = app.myono.ItUsers.insert(jdbc, "dentro");
        jdbc.update("UPDATE users SET onboarding_done_at = now() WHERE id = ?", id);
        String email = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, id);
        CurrentUserPrincipal athlete = new CurrentUserPrincipal(new CurrentUser(id, email, "Atleta",
                app.myono.model.Role.USER), "x", app.myono.model.AccountStatus.ACTIVE);
        mockMvc.perform(get("/login").with(org.springframework.security.test.web.servlet.request
                        .SecurityMockMvcRequestPostProcessors.user(athlete)))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/dashboard"));
        mockMvc.perform(get("/register").with(org.springframework.security.test.web.servlet.request
                        .SecurityMockMvcRequestPostProcessors.user(athlete)))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/dashboard"));
        mockMvc.perform(get("/register")).andExpect(status().isOk());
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
        mockMvc.perform(get("/img/myono-mark.svg")).andExpect(status().isOk());
        mockMvc.perform(get("/img/favicon-myono-pink-32.png")).andExpect(status().isOk());
    }

    /**
     * Il manifest arriva con l'impronta nel nome, e chi non è entrato lo legge (09/11).
     *
     * <p>Dopo il rebranding Luca vedeva ancora il nome e le icone di prima: {@code /manifest.json} aveva un nome fisso e un
     * anno di cache, e chi l'aveva già non lo richiedeva più. Con l'impronta un contenuto nuovo è un indirizzo nuovo. Lo si
     * guarda sulla pagina resa, perché è il filtro delle risorse di Spring a scriverlo, non il template.
     */
    @Test
    @DisplayName("la pagina nomina il manifest con l'impronta, e il manifest si legge senza accesso")
    void theManifestCarriesItsFingerprint() throws Exception {
        String page = mockMvc.perform(get("/")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        java.util.regex.Matcher link = java.util.regex.Pattern
                .compile("<link rel=\"manifest\" href=\"(/manifest-[0-9a-f]{32}\\.json)\">").matcher(page);
        org.assertj.core.api.Assertions.assertThat(link.find()).as("il manifest con l'impronta nel nome").isTrue();

        String manifest = mockMvc.perform(get(link.group(1))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        org.assertj.core.api.Assertions.assertThat(manifest).contains("\"name\": \"Myono\"");
    }

    /**
     * Una registrazione con il gettone mancante torna alla registrazione, con quello che si era scritto
     * (taglio 10, D1, 27/09), e dal 14/11 senza una sessione: un inoltro della stessa richiesta a
     * {@code /register/expired}, con i campi in un attributo della richiesta.
     *
     * <p><b>Prima del taglio 10</b> andava a {@code /login?expired}: chi aveva lasciato aperta la pagina, o l'aveva
     * compilata durante un rilascio, premeva «Crea account» e si ritrovava sulla pagina di <em>accesso</em> con «La
     * sessione è scaduta. Inserisci di nuovo le credenziali.» - senza un account e senza credenziali, e con tutto
     * quello che aveva scritto perso. <b>Fino al 14/11</b> i campi stavano in un flash, in una sessione aperta per
     * tenerlo: un ciclo di queste richieste da un indirizzo solo riempiva la memoria. La garanzia vera resta: nessun
     * account nasce.
     *
     * <p>Il caso vero è questo, <b>senza cookie del gettone</b>: il rifiuto è «Missing», e passa dalla strategia della
     * sessione non valida, non dal gestore degli accessi negati (critica del server al piano, E1). MockMvc non esegue
     * l'inoltro: la pagina resa la guarda {@code ASessionOpensOnlyWhereItIsCountedIT}, sul Tomcat vero.
     */
    @Test
    @DisplayName("una registrazione senza gettone si ridisegna da sé, con i campi, senza sessione e senza account")
    void aStaleSignUpComesBackToItsForm() throws Exception {
        String email = "csrf-rejected@example.com";

        var refused = mockMvc.perform(staleSignUp(email).header("Sec-Fetch-Site", "same-origin"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .forwardedUrl(app.myono.config.StaleVisit.SIGN_UP_AGAIN))
                .andReturn();

        assertThat(userAccounts.existsByEmailIgnoreCase(email)).isFalse();
        // Che nessuna sessione nasca non si guarda qui: il csrf() delle altre prove di questa classe mette nella catena un
        // deposito di Spring che tiene i gettoni in sessione (src/test/CLAUDE.md). Lo conta il Tomcat vero, in
        // ASessionOpensOnlyWhereItIsCountedIT.
        var kept = refused.getRequest().getAttribute(app.myono.config.StaleVisit.KEPT);
        assertThat(String.valueOf(kept)).as("mai la password e mai i consensi")
                .contains("csrf-rejected@example.com").contains("Giulia Rossi").contains("atomic")
                .doesNotContain("correct horse battery").doesNotContain("Consent").doesNotContain("Accepted");
    }

    /** Con un gettone sbagliato («Invalid») l'esito è lo stesso: l'altra porta, la stessa regola. */
    @Test
    @DisplayName("una registrazione con un gettone sbagliato si ridisegna anche lei")
    void aWrongTokenComesBackToTheFormToo() throws Exception {
        String email = "csrf-wrong@example.com";
        mockMvc.perform(staleSignUp(email).with(csrf().useInvalidToken()))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .forwardedUrl(app.myono.config.StaleVisit.SIGN_UP_AGAIN));

        assertThat(userAccounts.existsByEmailIgnoreCase(email)).isFalse();
    }

    /**
     * Un altro sito può far partire un {@code POST /register} dal browser di qualcuno: il cookie Lax non parte, il
     * rifiuto è «Missing», e rimettere i valori riempirebbe il modulo della vittima con l'indirizzo di chi
     * attacca (critica del server, E4). Solo una richiesta che dice di venire da qui si porta dietro i campi - e
     * dal giro 10 (S-238) quella da un altro sito non torna nemmeno al modulo: è rifiutata. Che lo sia senza sessione
     * e senza cookie lo prova {@link ASessionOpensOnlyWhereItIsCountedIT}, in un contesto senza {@code csrf()}.
     */
    @Test
    @DisplayName("un invio da un altro sito non torna al modulo e non tiene niente")
    void aSignUpFromAnotherSiteKeepsNothing() throws Exception {
        var refused = mockMvc.perform(staleSignUp("attacker@example.com").header("Sec-Fetch-Site", "cross-site"))
                .andExpect(status().isForbidden())
                .andReturn();

        assertThat(userAccounts.existsByEmailIgnoreCase("attacker@example.com")).isFalse();
    }

    /**
     * Una data scritta a mano nel modulo non diventa un 500 quando torna: il campo resta vuoto (E16). La pagina come la
     * disegna l'inoltro di {@code StaleVisit}, con i campi nell'attributo della richiesta.
     */
    @Test
    @DisplayName("una data impossibile torna come campo vuoto, non come errore")
    void aDateWrittenByHandComesBackEmpty() throws Exception {
        String page = mockMvc.perform(post(app.myono.config.StaleVisit.SIGN_UP_AGAIN).with(csrf())
                        .requestAttr(app.myono.config.StaleVisit.KEPT,
                                java.util.Map.of("email", "date@example.com", "birthDate", "2026-99-99"))
                        .header("Accept-Language", "it"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(page).contains("Il modulo è scaduto")
                .contains("value=\"date@example.com\"")
                .doesNotContain("2026-99-99");
    }

    /**
     * Un collegamento a {@code /register} aperto da un telefono che ha ancora il cookie di una visita di prima
     * (dopo un rilascio le sessioni non ci sono più) finiva sulla pagina di accesso con «La sessione è scaduta»,
     * prima ancora di scrivere una lettera (critica del server, E1). Una pagina pubblica torna a sé stessa.
     */
    @Test
    @DisplayName("una pagina pubblica aperta con un cookie morto torna a sé stessa, non all'accesso")
    void aPublicPageWithADeadCookieIsItself() throws Exception {
        mockMvc.perform(get("/register").with(deadSession()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/register"));
        mockMvc.perform(get("/privacy-policy").with(deadSession()))
                .andExpect(redirectedUrl("/privacy-policy"));
    }

    /**
     * E senza aprire una sessione (verifica del server del taglio 10, F2): la risposta apriva una sessione nuova a
     * ogni richiesta, quindi mille {@code GET /} con mille cookie inventati erano mille sessioni in memoria per
     * mezz'ora, su pagine che il limite di S-202 non conta. Ora il cookie morto si cancella, e la richiesta dopo -
     * senza cookie - è la pagina, non un altro giro.
     */
    @Test
    @DisplayName("una pagina pubblica con un cookie morto: il cookie si cancella, nessuna sessione, poi la pagina")
    void aDeadCookieOnAPublicPageOpensNoSession() throws Exception {
        for (String page : new String[] {"/", "/register", "/css/app.css"}) {
            var answer = mockMvc.perform(get(page).with(deadSession()))
                    .andExpect(redirectedUrl(page))
                    .andReturn();
            assertThat(answer.getRequest().getSession(false)).as("nessuna sessione per " + page).isNull();
            var cleared = answer.getResponse().getCookie("JSESSIONID");
            assertThat(cleared).as("il cookie morto si cancella su " + page).isNotNull();
            assertThat(cleared.getMaxAge()).isZero();
            assertThat(cleared.getPath()).isEqualTo("/");
        }
        mockMvc.perform(get("/")).andExpect(status().isOk());
    }

    /** L'accesso resta com'era: un modulo di accesso scaduto è davvero una sessione scaduta. */
    @Test
    @DisplayName("un accesso senza sessione va ancora a /login?expired, e una pagina protetta anche")
    void aStaleSignInStillSaysExpired() throws Exception {
        mockMvc.perform(post("/login").param("username", "a@b.c").param("password", "x"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?expired"));
        mockMvc.perform(get("/dashboard").with(deadSession()))
                .andExpect(redirectedUrl("/login?expired"));
    }

    /** Un modulo di registrazione compilato, senza gettone. */
    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder staleSignUp(
            String email) {
        return post("/register")
                .param("email", email)
                .param("password", "correct horse battery")
                .param("confirmPassword", "correct horse battery")
                .param("displayName", "Giulia Rossi")
                .param("birthDate", ADULT_BIRTH_DATE)
                // Un colore che c'è e non è quello predefinito: «volt» se n'è andato con le tavolozze di main, e
                // un id sconosciuto non si tiene, e la pagina segna il rosa predefinito: il colore non tornava, e la
                // prova era rossa dopo il rebase per un nome, non per un difetto.
                .param("preferredAccent", "atomic")
                .param("privacyAccepted", "true")
                .param("healthConsent", "true");
    }

    /** Un cookie di sessione che il server non conosce più (un rilascio, trenta minuti). */
    private static org.springframework.test.web.servlet.request.RequestPostProcessor deadSession() {
        return request -> {
            request.setRequestedSessionId("morta-" + java.util.UUID.randomUUID());
            request.setRequestedSessionIdValid(false);
            return request;
        };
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
                .andExpect(redirectedUrl("/login?registered"));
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
