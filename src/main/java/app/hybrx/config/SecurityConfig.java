package app.hybrx.config;

import app.hybrx.security.GracefulRememberMeServices;
import app.hybrx.security.LanguageAwareAuthenticationSuccessHandler;
import app.hybrx.security.LoginThrottleFilter;

import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.security.autoconfigure.actuate.web.servlet.EndpointRequest;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import java.time.Duration;
import javax.sql.DataSource;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.authentication.rememberme.JdbcTokenRepositoryImpl;
import org.springframework.security.web.authentication.rememberme.PersistentTokenBasedRememberMeServices;
import org.springframework.security.web.authentication.rememberme.PersistentTokenRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.RequestCacheConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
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
import org.springframework.security.web.util.matcher.AndRequestMatcher;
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
     * serves user-controlled script-capable content from its own origin. Hybrx does not: there is
     * no JSONP endpoint or framework that evaluates page strings. Profile photos are decoded and
     * re-encoded as JPEG before storage and are served only through the authenticated owner-scoped
     * controller; meal and schedule images are not stored. None becomes a same-origin script asset.
     * Nonces would therefore add response-wide complexity without permitting any inline script.
     */
    private static final String CONTENT_SECURITY_POLICY =
            "default-src 'self'; script-src 'self'; style-src 'self'; "
                    + "img-src 'self' data:; connect-src 'self'; object-src 'none'; "
                    + "frame-ancestors 'none'; base-uri 'self'; form-action 'self'";

    /**
     * The management port, and only the management port.
     *
     * <p>Measured before this existed: every endpoint on 9091 answered <b>302 to /login</b>, because
     * the chain below covers every request on every port and there is no athlete to sign in as on a
     * port that serves no login page. Two consequences, both real. The container health check of the
     * day — in {@code compose.yml}, deleted on 2026-09-17 along with the VPS path — fetched
     * {@code /actuator/health} and grepped for UP; a redirect to a login page never contains UP, so
     * the application container could never become healthy. And nothing
     * could scrape the metrics — including {@code ai.refusals}, the number that says a spending
     * limit is doing its job.
     *
     * <p>Scoped by {@code getLocalPort()} rather than by path alone. That is the whole safety
     * argument: the permissive rule can only ever apply to traffic that arrived on the management
     * port, which §7.11 keeps unpublished, so no proxy misconfiguration can turn this into a public
     * metrics endpoint. Only four endpoints are exposed at all
     * ({@code management.endpoints.web.exposure.include}) and each is a read; none carries personal
     * data — counters, timers, and health status.
     *
     * <p>CSRF stays on and sessions are stateless, which together mean any state-changing request
     * here is refused: no token can be supplied without a session, so a future endpoint exposed by
     * accident is still not something a POST can operate.
     */
    @Bean
    @Order(1)
    SecurityFilterChain managementChain(
            HttpSecurity http,
            @Value("${management.server.port:-1}") int managementPort) throws Exception {

        RequestMatcher arrivedOnManagementPort = request -> request.getLocalPort() == managementPort;
        return http
                .securityMatcher(new AndRequestMatcher(
                        EndpointRequest.toAnyEndpoint(), arrivedOnManagementPort))
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(RequestCacheConfigurer::disable)
                .build();
    }

    /**
     * What to do with a refusal, decided by whether anybody is signed in.
     *
     * <p>Anonymous: {@link StaleVisit}, the same object that answers a cookie for a session the server no
     * longer has. This handler sees only one of the two roads a stale form takes - a token that does not match
     * a live session; a token that was never in the session (the session went) is sent by Spring to the
     * invalid session strategy instead, which is the case that actually happens (taglio 10, D1, critica del
     * server E1). One object, so the two roads cannot answer differently: a form from another site is refused
     * where it stands (S-238), a stale sign-up goes back to its form, a public page to itself, anything else to
     * the sign-in page with the reason.
     *
     * <p>Signed in: the ordinary 403. Somebody asking for a page that is not theirs gets told so,
     * and bouncing them to sign in would be both wrong and confusing, since they already are.
     *
     * <p>A redirect rather than a forward, so the browser lands on a page with a fresh token in it.
     * Forwarding would re-render the form inside the failed POST, and the second attempt would fail for
     * the same reason as the first.
     */
    private static AccessDeniedHandler staleFormOr403(StaleVisit staleVisit) {
        AccessDeniedHandlerImpl refuse = new AccessDeniedHandlerImpl();
        refuse.setErrorPage("/error/403");
        return (request, response, denied) -> {
            Authentication who = SecurityContextHolder.getContext().getAuthentication();
            boolean anonymous = who == null || !who.isAuthenticated()
                    || who instanceof AnonymousAuthenticationToken;
            if (anonymous) {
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
    public static final List<String> PUBLIC_PAGES = List.of(
            "/", "/login", "/login/throttled", "/register", "/privacy-policy", "/terms",
            "/webhooks/strava",
            "/css/**", "/js/**", "/vendor/**", "/fonts/**", "/img/**",
            "/manifest.json", "/favicon.ico", "/favicon.svg", "/error/**",
            "/.well-known/assetlinks.json", "/apple-app-site-association",
            "/healthz");

    /** {@link #PUBLIC_PAGES} as a matcher, for {@link StaleVisit}. */
    static RequestMatcher publicPages() {
        var builder = org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher.withDefaults();
        return new org.springframework.security.web.util.matcher.OrRequestMatcher(
                PUBLIC_PAGES.stream().map(path -> (RequestMatcher) builder.matcher(path)).toList());
    }

    @Bean
    SecurityFilterChain filterChain(
            HttpSecurity http,
            LoginThrottleFilter loginThrottleFilter,
            LanguageAwareAuthenticationSuccessHandler successHandler,
            PersistentTokenBasedRememberMeServices rememberMeServices,
            SessionRegistry sessionRegistry,
            app.hybrx.util.ClientIpResolver clientIp,
            BoundedFlashMaps flashMaps,
            @Value("${app.public-base-url:}") String publicBaseUrl)
            throws Exception {
        StaleVisit staleVisit = new StaleVisit(flashMaps, publicPages(), publicBaseUrl);
        return http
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
                        // "/manifest.json" e' cio' che rende il sito installabile: il browser lo chiede senza
                        // credenziali, e dietro l'accesso tornerebbe la pagina di accesso al posto del JSON.
                        // "/favicon.svg" era nella <head> di ogni pagina e non qui: chi non aveva un accesso lo
                        // chiedeva e riceveva l'HTML della pagina di accesso al posto di un'immagine.
                        // The two app-association files: a phone fetches them before anybody has signed in,
                        // and they carry only what is printed on any copy of the app (AppAssociationController).
                        // "/healthz": l'healthcheck del deploy (S-004), che Railway chiama senza credenziali e
                        // che dice solo «ok» o «unavailable».
                        .requestMatchers(PUBLIC_PAGES.toArray(String[]::new))
                        .permitAll()
                        .anyRequest().authenticated())
                // Strava cannot know our session CSRF token. This exception is deliberately
                // limited to its machine callback; every browser endpoint remains protected.
                // The token stays in the session; FormTokens decides which requests may open one for it:
                // only the visit to a public form that LoginThrottleFilter counts (S-202, S-238).
                .csrf(csrf -> csrf.ignoringRequestMatchers("/webhooks/strava")
                        .csrfTokenRepository(new app.hybrx.security.FormTokens()))
                .formLogin(form -> form
                        .loginPage("/login")
                        // The handler applies the athlete's saved UI language, then goes to the
                        // dashboard - or to the guided setup, for an account that has not done it.
                        .successHandler(successHandler)
                        // Where a failed sign-in goes, and the SECURITY line it leaves (S-018);
                        // the pending message only for a password that matches, because the
                        // provider checks it first (passwordFirst, S-248). FailedLoginHandler.
                        .failureHandler(new app.hybrx.security.FailedLoginHandler(clientIp, flashMaps))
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
                        .addLogoutHandler(app.hybrx.security.SessionTerminator.FORGET_THE_BROWSER))
                // A stale form is a retry, not a dead end.
                //
                // Reported from production: "a volte quando accedi mi porta su questa pagina" -
                // Accesso negato - "dopodiché premendo torna alla dashboard chiede di reinserire le
                // credenziali". The sign-in page carries a CSRF token belonging to a session; when that
                // session is gone - it expired, or the server restarted, which on this deployment happens on
                // every release - posting the form fails the CSRF check, and an access denied for an
                // anonymous visitor was rendered as a 403 page with no way forward.
                //
                // WHO is being refused decides first: somebody already signed in gets a real 403 - a page
                // that is not theirs. For an anonymous refusal the URL decides too, since taglio 10 (D1):
                // a stale sign-up is not a stale sign-in, and sending it to the sign-in page told somebody
                // with no account to type their credentials again. StaleVisit has the rules, and it is also
                // the invalid session strategy below, because a token missing from the session reaches
                // that one and not this handler.
                .exceptionHandling(handling -> handling.accessDeniedHandler(staleFormOr403(staleVisit)))
                .sessionManagement(session -> session
                        // A brand-new session id is issued at login, so a session fixed by an
                        // attacker before login becomes worthless. This is Spring's default;
                        // stated explicitly so it reads as a decision, not an accident.
                        .sessionFixation(fixation -> fixation.migrateSession())
                        // The same event arriving by the other door: a cookie for a session the
                        // server no longer has, and a form whose token was in it (CsrfConfigurer hands a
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
                        .contentSecurityPolicy(csp -> csp.policyDirectives(CONTENT_SECURITY_POLICY))
                        .httpStrictTransportSecurity(hsts -> hsts
                                .maxAgeInSeconds(31_536_000)
                                .includeSubDomains(true))
                        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER))
                        // La posizione solo alla corsa dal vivo, il resto come sempre: PagePermissions sceglie dal
                        // percorso, un'intestazione sola per risposta (10/10).
                        .addHeaderWriter(new PagePermissions()))
                // Throttle runs before authentication so brute-force attempts never reach BCrypt.
                .addFilterBefore(loginThrottleFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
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
        byte[] random = new byte[32];
        new java.security.SecureRandom().nextBytes(random);
        return java.util.Base64.getEncoder().encodeToString(random);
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
     * reading a cookie jar; "hybrx-remember" says whose it is, and the logout handler above clears
     * the same name.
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
        PersistentTokenBasedRememberMeServices services =
                new GracefulRememberMeServices(key, users, tokens);
        services.setParameter("remember-me");
        services.setCookieName("hybrx-remember");
        services.setTokenValiditySeconds((int) Duration.ofDays(days).toSeconds());
        services.setUseSecureCookie(secure);
        // Spring sets HttpOnly and Secure itself; SameSite is the one attribute it leaves to us.
        services.setCookieCustomizer(cookie -> cookie.setAttribute("SameSite", "Lax"));
        return services;
    }

    /**
     * The two forwarded-header filters, in an order that is certain.
     *
     * <p>Hygiene first, then the framework's own. With {@code server.forward-headers-strategy=none}
     * Boot registers neither, so the order is ours: hygiene at the highest precedence, the framework
     * one right after it. Security audit of September 2026, A-2.
     */
    @Bean
    FilterRegistrationBean<ForwardedHeaderHygieneFilter> forwardedHeaderHygiene(
            @Value("${app.public-base-url:}") String publicBaseUrl) {
        FilterRegistrationBean<ForwardedHeaderHygieneFilter> registration =
                new FilterRegistrationBean<>(new ForwardedHeaderHygieneFilter(publicBaseUrl));
        registration.setOrder(org.springframework.core.Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }

    @Bean
    FilterRegistrationBean<org.springframework.web.filter.ForwardedHeaderFilter> forwardedHeaders() {
        FilterRegistrationBean<org.springframework.web.filter.ForwardedHeaderFilter> registration =
                new FilterRegistrationBean<>(new org.springframework.web.filter.ForwardedHeaderFilter());
        registration.setOrder(org.springframework.core.Ordered.HIGHEST_PRECEDENCE + 1);
        return registration;
    }

    /** The webhook body cap, ahead of everything else in the servlet chain. */
    @Bean
    FilterRegistrationBean<WebhookBodyLimitFilter> webhookBodyLimit() {
        FilterRegistrationBean<WebhookBodyLimitFilter> registration =
                new FilterRegistrationBean<>(new WebhookBodyLimitFilter());
        registration.addUrlPatterns(WebhookBodyLimitFilter.PATH);
        registration.setOrder(org.springframework.core.Ordered.HIGHEST_PRECEDENCE + 2);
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
                response.sendRedirect(signIn);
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
            app.hybrx.security.DatabaseUserDetailsService users, PasswordEncoder passwords) {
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
            app.hybrx.security.DatabaseUserDetailsService users, PasswordEncoder passwords) {
        return passwordFirst(users, passwords);
    }

    /**
     * BCrypt at strength 12 (spec §7.2): costly enough to make cracking a stolen dump
     * uneconomical, fast enough (~200–300 ms) not to hurt login.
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
    PasswordEncoder passwordEncoder() {
        return new DelegatingPasswordEncoder("bcrypt", Map.of("bcrypt", new BCryptPasswordEncoder(12)));
    }
}
