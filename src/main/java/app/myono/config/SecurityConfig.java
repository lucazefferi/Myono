package app.myono.config;

import app.myono.security.GracefulRememberMeServices;
import app.myono.security.LanguageAwareAuthenticationSuccessHandler;
import app.myono.security.LoginThrottleFilter;

import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import java.time.Duration;
import javax.sql.DataSource;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.authentication.rememberme.JdbcTokenRepositoryImpl;
import org.springframework.security.web.authentication.rememberme.PersistentTokenBasedRememberMeServices;
import org.springframework.security.web.authentication.rememberme.PersistentTokenRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.RequestCacheConfigurer;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.core.session.SessionRegistry;
import java.util.List;
import org.springframework.security.web.authentication.RememberMeServices;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.security.web.session.ConcurrentSessionFilter;
import org.springframework.security.web.session.SessionInformationExpiredStrategy;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.AccessDeniedHandlerImpl;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.session.HttpSessionEventPublisher;
import org.springframework.security.web.util.matcher.RequestMatcher;

/**
 * Central security configuration (spec Appendix C, §7.2–§7.5).
 *
 * <p>Design decisions worth knowing before changing anything here:
 *
 * <ul>
 *   <li><b>Deny by default</b> — only the login/registration pages and static assets are public;
 *       every new endpoint is authenticated unless someone deliberately opens it.
 *   <li><b>Server-side sessions, no JWT</b> — the frontend is server-rendered on the same origin,
 *       so a session cookie is both simpler and safer than a token in the browser: instant
 *       revocation, no refresh-token dance, CSRF handled natively (spec §1.6).
 *   <li><b>CSRF stays on for {@code /api/**}</b> — those endpoints are called by the browser with
 *       the session cookie, which makes them exactly as forgeable as a form. Turning CSRF off
 *       there "because they are APIs" would open the hole the protection exists to close (§7.4).
 *   <li><b>Strict CSP with no {@code unsafe-inline}</b> — affordable because all assets are
 *       self-hosted and templates carry no inline scripts or styles (§5.2, §7.5).
 * </ul>
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    /**
     * CSP mirrors spec §7.5. The Permissions-Policy is {@link PagePermissions}: the microphone for dictation, the
     * location only on the live run (10/10).
     *
     * <p>{@code object-src 'none'} was added after a scan of production asked for it, and it is
     * worth having even though {@code default-src 'self'} already covers it: {@code object-src} is
     * one of the directives that does <em>not</em> fall back to {@code default-src} in every engine,
     * and what it governs — {@code <object>}, {@code <embed>}, {@code <applet>} — is a class of
     * plugin content this application will never have a use for. Stating "none" costs a dozen
     * characters and closes it in every browser rather than in most.
     *
     * <p>The same scan also flagged {@code script-src 'self'} as risky when an application
     * serves user-controlled script-capable content from its own origin. Myono does not: there is
     * no JSONP endpoint or framework that evaluates page strings. Profile photos are decoded and
     * re-encoded as JPEG before storage and are served only through the authenticated owner-scoped
     * controller; meal and schedule images are not stored. None becomes a same-origin script asset.
     * Nonces would therefore add response-wide complexity without permitting any inline script.
     *
     * <p>Written by {@link PageContentSecurity} since 21/11, which keeps this policy for every page but the registration:
     * there the Turnstile check needs Cloudflare's script and frame, and the policy names {@code challenges.cloudflare.com}
     * for those two directives and nothing else.
     *
     * <p>{@code media-src 'self' blob:} since 05/12: the share card takes a video as its background, and a video is read
     * from the athlete's own file as an object URL ({@code story.js}, scegliVideo). A data: URI would hold the whole clip in
     * a string. {@code blob:} names only URLs this page made itself from a file the athlete picked; images stay on
     * {@code data:}.
     */
    private static final String CONTENT_SECURITY_POLICY =
            "default-src 'self'; script-src 'self'; style-src 'self'; "
                    + "img-src 'self' data:; media-src 'self' blob:; connect-src 'self'; object-src 'none'; "
                    + "frame-ancestors 'none'; base-uri 'self'; form-action 'self'";

    /**
     * What to do with a refusal, decided by whether anybody is signed in.
     *
     * <p>Anonymous: {@link StaleVisit}, the same object that answers a cookie for a session the server no
     * longer has. This handler sees only one of the two roads a stale form takes - a token that does not match
     * the cookie; a request with no token cookie at all is sent by Spring to the invalid session strategy instead
     * (taglio 10, D1, critica del server E1). One object, so the two roads cannot answer differently: a form from
     * another site is refused where it stands (S-238), a stale sign-up is drawn again with what was typed, a public
     * page goes back to itself, anything else to the sign-in page with the reason.
     *
     * <p>Signed in: the ordinary 403. Somebody asking for a page that is not theirs gets told so,
     * and bouncing them to sign in would be both wrong and confusing, since they already are.
     *
     * <p>The page drawn after a refusal carries the token of the cookie the answer leaves - the one that came, or the
     * one the CSRF filter has just written - so the second attempt does not fail for the same reason as the first.
     */
    private static AccessDeniedHandler staleFormOr403(StaleVisit staleVisit) {
        AccessDeniedHandlerImpl refuse = new AccessDeniedHandlerImpl();
        refuse.setErrorPage("/error/403");
        return (request, response, denied) -> {
            if (!StaleVisit.signedIn()) {
                staleVisit.answer(request, response);
                return;
            }
            refuse.handle(request, response, denied);
        };
    }

    /**
     * The pages anybody may open, before signing in: one list, read by the rule that opens them and by
     * {@link StaleVisit}, which sends a visit with a dead cookie back to the same page when it is one of them.
     * The reasons for each are next to it in {@link #filterChain}.
     */
    public static final List<String> PUBLIC_PAGES = java.util.stream.Stream.concat(
            java.util.stream.Stream.of("/", "/login", "/login/throttled",
                    app.myono.security.FailedLoginHandler.REFUSED_VIEW, "/register", StaleVisit.SIGN_UP_AGAIN,
                    "/privacy-policy", "/terms", "/assistenza", "/guida/iphone", "/guida/android", "/error/**", "/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness",
                    "/.well-known/apple-app-site-association"),
            staticFiles().stream()).toList();

    /**
     * The files of {@code static/}, a part of {@link #PUBLIC_PAGES}: also where a remembered device is not looked up
     * ({@link GracefulRememberMeServices}, 14/11), because nothing in them depends on who asks. A method and not a field,
     * so that the order of two static initialisers cannot leave {@link #PUBLIC_PAGES} without them.
     */
    public static List<String> staticFiles() {
        return List.of("/css/**", "/js/**", "/vendor/**", "/fonts/**", "/img/**", "/audio/**", "/manifest*.json", "/favicon.ico");
    }

    /** {@link #PUBLIC_PAGES} as a matcher, for {@link StaleVisit}. */
    static RequestMatcher publicPages() {
        return matching(PUBLIC_PAGES);
    }

    /** A list of path patterns as one matcher: {@link #publicPages}, and the static files for the remembered device. */
    static RequestMatcher matching(List<String> paths) {
        var builder = org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher.withDefaults();
        return new org.springframework.security.web.util.matcher.OrRequestMatcher(
                paths.stream().map(path -> (RequestMatcher) builder.matcher(path)).toList());
    }

    @Bean
    SecurityFilterChain filterChain(
            HttpSecurity http,
            LoginThrottleFilter loginThrottleFilter,
            AthleteRequestBudget requestBudget,
            LanguageAwareAuthenticationSuccessHandler successHandler,
            PersistentTokenBasedRememberMeServices rememberMeServices,
            SessionRegistry sessionRegistry,
            app.myono.util.ClientIpResolver clientIp,
            app.myono.security.PushLogout pushLogout,
            app.myono.security.SignInAtSignUp signUp,
            @Value("${app.public-base-url:}") String publicBaseUrl)
            throws Exception {
        StaleVisit staleVisit = new StaleVisit(publicPages(), publicBaseUrl);
        // The token in a cookie, and none written to a form from another site: the same question StaleVisit asks.
        app.myono.security.FormTokens tokens = new app.myono.security.FormTokens(staleVisit::fromElsewhere);
        SecurityFilterChain chain = http
                .authorizeHttpRequests(auth -> auth
                        // Static assets are public because the sign-in page needs them. Fonts are
                        // on this list for a reason worth stating: a font request that gets
                        // redirected to the login page returns HTML, the browser rejects it as a
                        // malformed font, and the sign-in page silently falls back to system type.
                        //
                        // /img/** is the same story with a worse ending. The stylesheet paints the
                        // background artwork on the sign-in page too; left authenticated, that
                        // request was redirected to /login and became Spring Security's *saved
                        // request*, so the first thing an athlete saw after typing their password
                        // was the raw SVG file. Found by logging in. These files are decoration
                        // shipped in the jar - there is nothing in them to protect. Uploads are not
                        // here: those are served by their own controller, per owner.
                        // "/" is the vetrina: what the application does, before anybody is asked
                        // for a password. LandingController sends a signed-in athlete on to the
                        // dashboard, which is authenticated as it always was.
                        // The list is PUBLIC_PAGES, above, because StaleVisit reads it too; the reasons
                        // stay here, one per line of it:
                        // "/privacy-policy" e "/terms": il modulo di registrazione chiede di spuntare
                        // "accetto l'informativa", e un consenso dato contro un documento chiuso dietro una
                        // password non e' un consenso informato - le condizioni lette solo dopo essersi
                        // registrati sono condizioni accettate alla cieca. Da non confondere con "/privacy",
                        // i dati dell'atleta, che resta autenticata.
                        // "/guida/iphone" e "/guida/android" (31/12): come si installa l'app, letta anche prima di iscriversi.
                        // "/manifest*.json" e' cio' che rende il sito installabile: il browser lo chiede senza
                        // credenziali, e dietro l'accesso tornerebbe la pagina di accesso al posto del JSON. Con
                        // l'asterisco dal 09/11: la pagina lo nomina con l'impronta, /manifest-<hash>.json.
                        // "/favicon.ico" lo chiede il browser da solo, senza credenziali: dietro l'accesso tornerebbe
                        // l'HTML della pagina di accesso al posto di un'immagine (com'era successo a "/favicon.svg",
                        // tolta il 22/10 con le favicon sotto /img).
                        // "/login/refused" e "/register/expired" (14/11): dove un accesso o una registrazione rifiutati si
                        // disegnano di nuovo, con un inoltro della richiesta rifiutata (FailedLoginHandler, StaleVisit);
                        // l'inoltro passa anche lui da questa regola.
                        // "/actuator/health" e le sue due sonde: le tre pagine di salute, le stesse di Fedelix. Railway
                        // chiama "/actuator/health/readiness" a ogni deploy (S-004), senza credenziali; dicono solo lo
                        // stato. Dal 12/11 al posto di "/healthz". I tre percorsi esatti, non tutto quello che sta
                        // sotto, e con un tetto (HealthPageThrottle).
                        // "/.well-known/apple-app-site-association" (22/11, §92): lo legge Apple senza credenziali per
                        // lasciare che l'app iPhone riempia la password del sito; nomina solo l'app, che sta scritta su
                        // ogni sua copia (AppAssociationController).
                        .requestMatchers(PUBLIC_PAGES.toArray(String[]::new))
                        .permitAll()
                        .anyRequest().authenticated())
                // The token in a cookie, not in the session (14/11, «fai come Fedelix»): whoever has not signed in
                // keeps nothing on the server, and the token outlives the thirty minutes of a session. FormTokens.
                .csrf(csrf -> csrf.csrfTokenRepository(tokens).sessionAuthenticationStrategy(rotateAtSignIn(tokens)))
                .formLogin(form -> form
                        .loginPage("/login")
                        // The handler applies the athlete's saved UI language, then goes to the
                        // dashboard - or to the guided setup, for an account that has not done it.
                        .successHandler(successHandler)
                        // Where a failed sign-in goes - the page drawn again from the refused request - and the
                        // SECURITY line it leaves (S-018); the pending message only for a password that matches,
                        // because the provider checks it first (passwordFirst, S-248). FailedLoginHandler.
                        .failureHandler(new app.myono.security.FailedLoginHandler(clientIp))
                        .permitAll())
                /*
                  "Mantieni l'accesso", and the reason it is worth having here beyond convenience:
                  this deployment restarts on every release, so every session dies with it. Without a
                  remembered device an athlete is signed out by our deploys, several times a week.

                  The persistent scheme, never the hash-based one. See V49 for why: the cookie is a
                  series and a token, the token is rotated on every use, a stolen cookie is detectable
                  and the whole series is invalidated when it is, and revoking one is a DELETE.

                  Thirty days. Long enough to be the point of the feature, short enough that a phone
                  left in a drawer does not stay signed in for a year.
                 */
                .rememberMe(remember -> remember.rememberMeServices(rememberMeServices))
                // No request cache. The default saved every refused anonymous request - all its
                // parameters - in a new session, to follow it after sign-in; sessions live in memory
                // for thirty minutes with no ceiling, so a GET with nine hundred short parameters
                // weighed over 100 KB of heap and some twelve thousand of them stopped the process
                // (scan, giro 4). And no sign-in ever followed it: every one goes to the dashboard
                // (LanguageAwareAuthenticationSuccessHandler).
                .requestCache(RequestCacheConfigurer::disable)
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        // Alla vetrina, non al form di accesso. Chi esce non sta cercando di
                        // rientrare - se lo stesse facendo non sarebbe uscito - e un modulo di
                        // credenziali come risposta a "esci" e' l'unica pagina che non risponde
                        // alla cosa appena chiesta. La conferma la porta il parametro, che la
                        // vetrina rende come una riga sotto la barra.
                        .logoutSuccessUrl("/?loggedOut")
                        .invalidateHttpSession(true)
                        // The remembered device goes with the session. Spring's logout handler does
                        // the delete through the token repository; the cookie is cleared as well,
                        // so a browser that never sends it back cannot be signed in by a row nobody
                        // could reach to remove. And what the browser keeps of this site goes too:
                        // htmx used to save whole pages of the athlete in localStorage - name, race,
                        // weeks, the CSRF token - and they outlived the logout, on a shared computer
                        // and in the app's WebView (scan S-121). The layout no longer lets it write
                        // them; Clear-Site-Data clears what was written before, and the folds'
                        // open-or-closed memory goes with it, which is the price. The same handler
                        // runs after an account deletion, which until 24/09 did neither (S-178).
                        .addLogoutHandler(app.myono.security.SessionTerminator.FORGET_THE_BROWSER)
                        // E il telefono che esce non riceve più le notifiche di chi esce (27/11, PushLogout).
                        .addLogoutHandler(pushLogout))
                // A stale form is a retry, not a dead end.
                //
                // Reported from production: "a volte quando accedi mi porta su questa pagina" -
                // Accesso negato - "dopodiché premendo torna alla dashboard chiede di reinserire le
                // credenziali". The sign-in page carried a CSRF token belonging to a session; when that
                // session was gone - it expired, or the server restarted, which on this deployment happens on
                // every release - posting the form failed the CSRF check, and an access denied for an
                // anonymous visitor was rendered as a 403 page with no way forward. Since 14/11 the token lives
                // in a cookie and outlives both; it still fails when the cookie is gone (the browser closed).
                //
                // WHO is being refused decides first: somebody already signed in gets a real 403 - a page
                // that is not theirs. For an anonymous refusal the URL decides too, since taglio 10 (D1):
                // a stale sign-up is not a stale sign-in, and sending it to the sign-in page told somebody
                // with no account to type their credentials again. StaleVisit has the rules, and it is also
                // the invalid session strategy below, because a request with no token cookie reaches
                // that one and not this handler.
                .exceptionHandling(handling -> handling.accessDeniedHandler(staleFormOr403(staleVisit)))
                .sessionManagement(session -> session
                        // A brand-new session id is issued at login, so a session fixed by an
                        // attacker before login becomes worthless. This is Spring's default;
                        // stated explicitly so it reads as a decision, not an accident.
                        .sessionFixation(fixation -> fixation.migrateSession())
                        // The same event arriving by the other door: a cookie for a session the
                        // server no longer has, and a form with no token cookie (CsrfConfigurer hands a
                        // missing token to this strategy). Without it, a silent new session and an athlete
                        // left wondering why they were signed out; with a plain URL, a stale sign-up sent to
                        // the sign-in page (taglio 10, D1). StaleVisit.
                        .invalidSessionStrategy(staleVisit)
                        // A session expired by the limit, or by a password change, signs out that
                        // device only. Spring's default runs every logout handler, and the
                        // remember-me one deletes the athlete's tokens on every device: a fourth
                        // sign-in would have signed out the other three.
                        .withObjectPostProcessor(new ObjectPostProcessor<ConcurrentSessionFilter>() {
                            @Override
                            public <O extends ConcurrentSessionFilter> O postProcess(O filter) {
                                filter.setLogoutHandlers(expiredSessionLogout(rememberMeServices));
                                return filter;
                            }
                        })
                        .maximumSessions(3)
                        // A bean, not the private one Spring would build: changing the password
                        // has to find the athlete's other sessions to expire them (S-024).
                        .sessionRegistry(sessionRegistry)
                        // And what that session answers afterwards: see expiredSession. Not the
                        // same thing as the invalid session strategy above - that one is a cookie for a session
                        // the server no longer has; this one is a session the server still has and
                        // has closed. Two doors, and taglio 10 works on the first.
                        .expiredSessionStrategy(expiredSession()))
                .headers(headers -> headers
                        // La CSP di sempre, e sulle pagine con la verifica di Cloudflare anche il suo script e il suo
                        // riquadro (21/11, Turnstile): uno scrittore solo, che sceglie dal percorso.
                        .addHeaderWriter(new PageContentSecurity(CONTENT_SECURITY_POLICY))
                        .httpStrictTransportSecurity(hsts -> hsts
                                .maxAgeInSeconds(31_536_000)
                                .includeSubDomains(true))
                        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER))
                        // La posizione solo alla corsa dal vivo, il resto come sempre: PagePermissions sceglie dal
                        // percorso, un'intestazione sola per risposta (10/10).
                        .addHeaderWriter(new PagePermissions()))
                // Throttle runs before authentication so brute-force attempts never reach BCrypt.
                .addFilterBefore(loginThrottleFilter, UsernamePasswordAuthenticationFilter.class)
                // Who may send a file, and how many bytes of files arrive at once, before the CSRF check reads the body
                // into the spool: UploadGate (14/11). Built here and not a bean, so it is registered once.
                .addFilterBefore(new UploadGate(sessionRegistry, expiredSession(), rememberedBy(rememberMeServices)),
                        org.springframework.security.web.csrf.CsrfFilter.class)
                // How many requests an athlete makes, together and over time, once signed in - the cookie of «Mantieni
                // l'accesso» included: measured since 15/11, and past a limit refused with a 429 since 22/11
                // (AthleteRequestBudget).
                .addFilterAfter(requestBudget,
                        org.springframework.security.web.authentication.AnonymousAuthenticationFilter.class)
                .build();
        // The sign-up signs in through this chain's own session rules (31/12).
        signUp.through(http.getSharedObject(
                        org.springframework.security.web.authentication.session.SessionAuthenticationStrategy.class),
                http.getSharedObject(org.springframework.security.web.context.SecurityContextRepository.class),
                http.getSharedObject(org.springframework.security.web.authentication.RememberMeServices.class));
        return chain;
    }

    /**
     * When the CSRF token changes: at a sign-in with the password, as Spring does, and not at the sign-in a remembered
     * device does by itself (14/11, as Fedelix decided on 8/11).
     *
     * <p>A token that changes at sign-in is the defence against a token planted before it. The remembered device is not
     * that moment: the athlete typed nothing, and the page already open on the phone - the chat, the tracker after a
     * long rest - still has the token of the cookie. Rotated there, the first gesture after thirty minutes was refused
     * as a stale form, which is what keeping the token in a cookie is for. The session id still changes
     * ({@code migrateSession} below), and the token still changes at every sign-in with the password and at every
     * sign-out ({@code CsrfLogoutHandler}).
     */
    static org.springframework.security.web.authentication.session.SessionAuthenticationStrategy rotateAtSignIn(
            org.springframework.security.web.csrf.CsrfTokenRepository tokens) {
        org.springframework.security.web.csrf.CsrfAuthenticationStrategy rotate =
                new org.springframework.security.web.csrf.CsrfAuthenticationStrategy(tokens);
        return (authentication, request, response) -> {
            if (!(authentication instanceof org.springframework.security.authentication.RememberMeAuthenticationToken)) {
                rotate.onAuthentication(authentication, request, response);
            }
        };
    }

    /**
     * Di chi è il dispositivo ricordato di una richiesta, letto e non usato, per {@link UploadGate}: il servizio è il
     * nostro, e un altro - in una prova - non riconosce nessuno.
     */
    static java.util.function.Function<jakarta.servlet.http.HttpServletRequest, java.util.Optional<String>> rememberedBy(
            PersistentTokenBasedRememberMeServices services) {
        if (services instanceof GracefulRememberMeServices ours) {
            return ours::rememberedUsername;
        }
        return request -> java.util.Optional.empty();
    }

    /**
     * The key the scheme stamps its own authentication with, and why there is nothing to configure.
     *
     * <p>It was an environment variable for about an hour, and making it mandatory took production
     * down. The reasoning came from the other remember-me scheme: where the cookie is a signed
     * username, the key is what makes it unforgeable, every instance must agree on it, and a missing
     * one is fatal. That is not this scheme. Here the cookie carries a series and a token checked
     * against a row in {@code persistent_logins}; the key never leaves the process, and only stamps
     * the authentication object so that the provider — in the same JVM — recognises its own work.
     *
     * <p>So it is generated once per instance: 256 bits of SecureRandom, stronger than anything
     * typed into a dashboard. A remembered device survives a restart that generates a new one,
     * because it is proved by its row and not by this value. Verified in a browser against the
     * running application rather than assumed.
     *
     * <p>Which leaves nothing to set, nothing to rotate and nothing to leak. Removed from the
     * properties, from the deployment guide and from every environment: an optional variable that
     * changes nothing is still one more thing somebody has to read about before deploying.
     */
    private static String rememberMeKey() {
        return java.util.Base64.getEncoder().encodeToString(app.myono.security.Randomness.bytes(32));
    }

    /**
     * Where a remembered device is written down.
     *
     * <p>Spring's own JDBC repository against the table V49 creates, whose column names are that
     * class's contract rather than ours to pick. {@code setCreateTableOnStartup} is deliberately not
     * called: schema belongs to Flyway, and a repository that quietly creates its own table is a
     * second source of truth about the database.
     */
    @Bean
    PersistentTokenRepository rememberMeTokenRepository(DataSource dataSource) {
        JdbcTokenRepositoryImpl tokens = new JdbcTokenRepositoryImpl();
        tokens.setDataSource(dataSource);
        return tokens;
    }

    /**
     * The remember-me service itself, and every decision in it is about the cookie.
     *
     * <p><b>Secure and HttpOnly.</b> This cookie is a credential: script must not be able to read it,
     * and it must never cross plain HTTP. Secure is conditional only because the local build runs on
     * http://127.0.0.1 — set it unconditionally there and nothing can be tested. In production the
     * property is true and the flag is on.
     *
     * <p><b>SameSite=Lax</b>, set through the cookie customiser. A remembered device should sign
     * somebody in when they follow a link to the application, and never when another site makes a
     * request on their behalf.
     *
     * <p>This paragraph said the same thing for months while the customiser did not exist: the
     * javadoc described the intention, {@code JSESSIONID} got its SameSite from
     * {@code server.servlet.session.cookie.same-site}, and the one cookie that is actually a
     * credential went out without it. Found by the security audit of September 2026 (M-1), which
     * also found why nobody had noticed — the test named for the property read this source as text
     * and looked for three strings, none of them "SameSite". The property is now asserted the way
     * {@code CookieFlagsTest} asserts it for the other two cookies: by writing the cookie into a
     * response and reading the attribute back.
     *
     * <p><b>A name of our own.</b> The default is "remember-me", which says what it is to anybody
     * reading a cookie jar; "myono-remember" says whose it is, and the logout handler above clears
     * the same name. Until 22/11 the name of before the change of name was still read; a browser that has only that
     * one signs in again (DECISIONI 2026-11-22 (14)).
     */
    @Bean
    PersistentTokenBasedRememberMeServices rememberMeServices(
            @Value("${app.security.remember-me-days:30}") int days,
            @Value("${app.security.cookie-secure:true}") boolean secure,
            UserDetailsService users,
            PersistentTokenRepository tokens) {
        return rememberMeServices(rememberMeKey(), days, secure, users, tokens);
    }

    /**
     * The same object the bean returns, reachable without a Spring context so a test can write the
     * cookie it produces and look at it. Everything about the cookie is decided here and nowhere
     * else.
     */
    static PersistentTokenBasedRememberMeServices rememberMeServices(String key, int days,
            boolean secure, UserDetailsService users, PersistentTokenRepository tokens) {
        // Patient with the token it has just rotated: several requests after an expired session
        // used to look like a stolen cookie (S-057). See GracefulRememberMeServices.
        GracefulRememberMeServices services = new GracefulRememberMeServices(key, users, tokens);
        // Not on the files of static/: a cookie there was a database lookup for a stylesheet (14/11).
        services.notOn(matching(staticFiles()));
        services.setParameter("remember-me");
        services.setCookieName(GracefulRememberMeServices.COOKIE);
        services.setTokenValiditySeconds((int) Duration.ofDays(days).toSeconds());
        services.setUseSecureCookie(secure);
        // Spring sets HttpOnly and Secure itself; SameSite is the one attribute it leaves to us.
        services.setCookieCustomizer(cookie -> cookie.setAttribute("SameSite", "Lax"));
        return services;
    }

    /**
     * La porta di Cloudflare, prima dei filtri nostri (21/11, DA-FARE §95): decide se la richiesta è passata da
     * Cloudflare e, quando non lo è e deve esserlo, la ferma prima che un filtro nostro la conti o ne legga l'indirizzo.
     * Anche sul giro della pagina d'errore, dove nasconde soltanto il segreto.
     *
     * <p><b>L'obbligo lo decide il profilo {@code prod}</b>, quello che l'immagine mette su Railway (23/11, come in Fedelix,
     * {@code WebConfig.edgeSettings}): lì chi non porta il segreto prende 403, tranne le pagine di salute, e senza il segreto
     * l'app non parte. Senza il profilo, sul computer di sviluppo, è spento; le prove lo accendono quando lo provano. Era una variabile,
     * {@code APP_ORIGIN_AUTH_REQUIRED}, spenta per difetto e mai messa su Railway: chi chiamava Railway saltando Cloudflare
     * entrava. Niente interruttore: il giorno che Cloudflare avesse un guasto, si rimedia con un rilascio.
     */
    @Bean
    FilterRegistrationBean<OriginGate> originGate(@Value("${app.origin.auth-secret:}") String secret,
            org.springframework.core.env.Environment environment) {
        boolean required = environment.acceptsProfiles(org.springframework.core.env.Profiles.of("prod"));
        FilterRegistrationBean<OriginGate> registration = new FilterRegistrationBean<>(new OriginGate(secret, required));
        registration.setDispatcherTypes(jakarta.servlet.DispatcherType.REQUEST, jakarta.servlet.DispatcherType.ERROR);
        registration.setOrder(org.springframework.core.Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }

    /**
     * The two forwarded-header filters, in an order that is certain.
     *
     * <p>Hygiene first, then the framework's own. With {@code server.forward-headers-strategy=none}
     * Boot registers neither, so the order is ours: hygiene right after the gate of Cloudflare, the framework
     * one right after it. Security audit of September 2026, A-2.
     */
    @Bean
    FilterRegistrationBean<ForwardedHeaderHygieneFilter> forwardedHeaderHygiene(
            @Value("${app.public-base-url:}") String publicBaseUrl) {
        FilterRegistrationBean<ForwardedHeaderHygieneFilter> registration =
                new FilterRegistrationBean<>(new ForwardedHeaderHygieneFilter(publicBaseUrl));
        registration.setOrder(org.springframework.core.Ordered.HIGHEST_PRECEDENCE + 1);
        return registration;
    }

    @Bean
    FilterRegistrationBean<org.springframework.web.filter.ForwardedHeaderFilter> forwardedHeaders() {
        FilterRegistrationBean<org.springframework.web.filter.ForwardedHeaderFilter> registration =
                new FilterRegistrationBean<>(new org.springframework.web.filter.ForwardedHeaderFilter());
        registration.setOrder(org.springframework.core.Ordered.HIGHEST_PRECEDENCE + 2);
        return registration;
    }

    /**
     * Il tetto delle pagine di salute, dopo i due filtri qui sopra: conta per rete, e prima di loro l'indirizzo
     * sarebbe quello del proxy per tutti. Solo sui loro tre percorsi.
     */
    @Bean
    FilterRegistrationBean<HealthPageThrottle> healthPageThrottle(
            app.myono.util.RateLimiter limiter, app.myono.util.ClientIpResolver clientIp) {
        FilterRegistrationBean<HealthPageThrottle> registration =
                new FilterRegistrationBean<>(new HealthPageThrottle(limiter, clientIp));
        registration.addUrlPatterns(HealthPageThrottle.PAGES.toArray(String[]::new));
        registration.setOrder(org.springframework.core.Ordered.HIGHEST_PRECEDENCE + 3);
        return registration;
    }

    /**
     * What a session closed by the registry answers, after {@link #expiredSessionLogout} has signed this
     * device out: the fourth sign-in, a password changed elsewhere (S-024), an account deleted from another
     * device.
     *
     * <p>Spring's default answered 200 with its own English sentence in plain text - «This session has been
     * expired (possibly due to multiple concurrent logins being attempted as the same user).» - and only the
     * tap after landed on the sign-in page; on the phone's API it was a success for a request that had done
     * nothing (verifiche del taglio 9, 27/09). Now a page goes to {@code /login?expired}, like a session the
     * server has lost; an htmx request gets {@code HX-Redirect} with a 204, because a redirect followed by the
     * XHR would put the sign-in page inside the target; and {@code /api/**} gets a 401 with the code the
     * script reads as «sign in again» ({@code health-sync.js}).
     *
     * <p>Not the invalid session of {@link StaleVisit}: that is a cookie for a session the server no longer has
     * (a restart, a timeout), and it has its own door.
     */
    static SessionInformationExpiredStrategy expiredSession() {
        return event -> {
            HttpServletRequest request = event.getRequest();
            HttpServletResponse response = event.getResponse();
            String signIn = request.getContextPath() + "/login?expired";
            String path = request.getRequestURI().substring(request.getContextPath().length());
            if (path.startsWith("/api/")) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                response.setContentType("application/json");
                response.getWriter().write("{\"code\":\"SESSION\"}");
            } else if (request.getHeader("HX-Request") != null) {
                response.setStatus(HttpServletResponse.SC_NO_CONTENT);
                response.setHeader("HX-Redirect", signIn);
            } else {
                app.myono.security.Redirects.TO_THIS_SITE.sendRedirect(request, response, "/login?expired");
            }
        };
    }

    /**
     * What signing out an expired session does: this device's context and remember-me cookie, and
     * nothing on any other device (S-023, S-024).
     */
    static List<LogoutHandler> expiredSessionLogout(RememberMeServices rememberMe) {
        return List.of(new SecurityContextLogoutHandler(),
                (request, response, authentication) -> rememberMe.loginFail(request, response));
    }

    /**
     * The sessions open for each athlete: what enforces {@code maximumSessions(3)}, and what
     * {@code SessionTerminator} reads to close the others after a password change. A bean, so the
     * session-destroyed events published below reach it.
     */
    @Bean
    SessionRegistry sessionRegistry() {
        return new SessionRegistryImpl();
    }

    /**
     * Tells the session registry when a session ends.
     *
     * <p>Required by {@code maximumSessions(3)} above, and it was missing. The registry that
     * enforces the limit is populated when someone signs in and emptied only when it is told a
     * session was destroyed — and nothing was telling it. A session that ended by timing out, or by
     * the athlete simply closing the browser, stayed in it for the life of the process.
     *
     * <p>Two consequences, both real. The count was wrong: three sessions opened over a month from
     * three devices, all long expired, still filled the allowance, so the next sign-in force-expired
     * a session the athlete was actually using. And the registry grew without bound — a map of dead
     * sessions that nothing ever removed, in a process meant to run for weeks.
     *
     * <p>Spring Boot registers listener beans with the servlet container by itself, so declaring it
     * is the whole fix.
     */
    @Bean
    HttpSessionEventPublisher httpSessionEventPublisher() {
        return new HttpSessionEventPublisher();
    }

    /**
     * Stops Spring Boot from also registering {@link LoginThrottleFilter} as a plain servlet
     * filter.
     *
     * <p>Being a {@code @Component}, it would otherwise sit both in the servlet chain and in the
     * security chain. {@code OncePerRequestFilter} would keep it from running twice, but relying on
     * that leaves the execution order ambiguous. This way there is exactly one registration, placed
     * deliberately before authentication.
     */
    @Bean
    FilterRegistrationBean<LoginThrottleFilter> disableAutoRegistration(LoginThrottleFilter filter) {
        FilterRegistrationBean<LoginThrottleFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    /** Like {@link #disableAutoRegistration}: {@link AthleteRequestBudget} runs in the security chain only, after sign-in. */
    @Bean
    FilterRegistrationBean<AthleteRequestBudget> disableRequestBudgetRegistration(AthleteRequestBudget filter) {
        FilterRegistrationBean<AthleteRequestBudget> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    /**
     * The sign-in provider: the password first, then the state of the account.
     *
     * <p>Spring's default looks at "locked" and "disabled" <b>before</b> the password. That made the pending and
     * suspended messages a problem twice over: alone they told anybody that an address had an account, so the
     * failure handler checked the password again before showing them - and that second BCrypt was the leak.
     * A wrong password answered in ~0.30 s for an unknown address or an active account and ~0.59 s for one
     * pending or suspended: four tries said who had signed up to a health app (scan S-248, giro 10, 03/10).
     * Now nothing is checked before the password ({@code preAuthenticationChecks} empty) and the state is
     * checked after it
     * ({@link org.springframework.security.authentication.AccountStatusUserDetailsChecker}): a wrong password is «bad credentials» for
     * everybody, with one BCrypt (Spring hashes a dummy for an unknown address), and only the right one learns
     * that the account is waiting or suspended. {@code TheSignInChecksThePasswordOnceTest} counts the BCrypts.
     *
     * <p>Static so the tests build the very provider production uses; the password upgrade of
     * {@code UserDetailsPasswordService} is wired by hand, because declaring the provider switches off the
     * one Spring would have built from the beans.
     */
    public static org.springframework.security.authentication.dao.DaoAuthenticationProvider passwordFirst(
            app.myono.security.DatabaseUserDetailsService users, PasswordEncoder passwords) {
        org.springframework.security.authentication.dao.DaoAuthenticationProvider provider =
                new org.springframework.security.authentication.dao.DaoAuthenticationProvider(users);
        provider.setPasswordEncoder(passwords);
        provider.setUserDetailsPasswordService(users);
        provider.setPreAuthenticationChecks(nothingBeforeThePassword -> { });
        provider.setPostAuthenticationChecks(
                new org.springframework.security.authentication.AccountStatusUserDetailsChecker());
        return provider;
    }

    @Bean
    org.springframework.security.authentication.dao.DaoAuthenticationProvider authenticationProvider(
            app.myono.security.DatabaseUserDetailsService users, PasswordEncoder passwords) {
        return passwordFirst(users, passwords);
    }

    /**
     * BCrypt at strength 12 (spec §7.2): costly enough to make cracking a stolen dump
     * uneconomical, fast enough (~200–300 ms) not to hurt login - one at a time since 14/11
     * ({@link app.myono.security.BoundedPasswordEncoder}: one slot, two seconds of wait, one in line per network).
     *
     * <p>Wrapped in a {@link DelegatingPasswordEncoder} so hashes carry a {@code {bcrypt}} prefix.
     * That prefix is what makes a future migration to another algorithm painless: both formats can
     * coexist in the table while users are re-hashed on their next successful login - which
     * Spring only does because {@code DatabaseUserDetailsService} implements
     * {@code UserDetailsPasswordService} and {@link #passwordFirst} hands it to the provider. This sentence stood for months without that bean, which
     * is to say it described a migration that would never have started (security audit of
     * September 2026, B-9).
     */
    @Bean
    PasswordEncoder passwordEncoder(app.myono.util.ClientIpResolver clientIp, app.myono.util.RateLimiter limiter) {
        return new app.myono.security.BoundedPasswordEncoder(
                new DelegatingPasswordEncoder("bcrypt", Map.of("bcrypt", new BCryptPasswordEncoder(12))),
                () -> networkAsking(clientIp), limiter);
    }

    /**
     * The network of the request this thread is answering ({@code ClientIpResolver.networkOf}), or null outside a
     * request. Read from the request context, which Spring Boot's {@code RequestContextFilter} sets before the security
     * chain: the encoder is called from the sign-in filter, from the controllers and from the services, and none of
     * them should have to pass the address down for it.
     */
    static String networkAsking(app.myono.util.ClientIpResolver clientIp) {
        if (org.springframework.web.context.request.RequestContextHolder.getRequestAttributes()
                instanceof org.springframework.web.context.request.ServletRequestAttributes attributes) {
            return app.myono.util.ClientIpResolver.networkOf(clientIp.resolve(attributes.getRequest()));
        }
        return null;
    }
}
