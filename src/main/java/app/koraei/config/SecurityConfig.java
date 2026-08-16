package app.koraei.config;



import app.koraei.security.LanguageAwareAuthenticationSuccessHandler;
import app.koraei.security.LoginThrottleFilter;

import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.actuate.autoconfigure.security.servlet.EndpointRequest;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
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
@EnableMethodSecurity
public class SecurityConfig {

    /** CSP mirrors spec §7.5. `microphone=(self)` in Permissions-Policy enables voice dictation. */
    private static final String CONTENT_SECURITY_POLICY =
            "default-src 'self'; script-src 'self'; style-src 'self'; "
                    + "img-src 'self' data:; connect-src 'self'; frame-ancestors 'none'; "
                    + "base-uri 'self'; form-action 'self'";

    private static final String PERMISSIONS_POLICY = "microphone=(self), geolocation=(), camera=()";

    /**
     * The management port, and only the management port.
     *
     * <p>Measured before this existed: every endpoint on 9091 answered <b>302 to /login</b>, because
     * the chain below covers every request on every port and there is no athlete to sign in as on a
     * port that serves no login page. Two consequences, both real. The container health check in
     * {@code compose.yml} fetches {@code /actuator/health} and greps for UP; a redirect to a login
     * page never contains UP, so the application container could never become healthy. And nothing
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
     * <p>Anonymous: send them to the sign-in page with a reason. That covers the case this was
     * written for — a sign-in form whose CSRF token belongs to a session that no longer exists — and
     * every other anonymous refusal too, which all have the same remedy.
     *
     * <p>Signed in: the ordinary 403. Somebody asking for a page that is not theirs gets told so,
     * and bouncing them to sign in would be both wrong and confusing, since they already are.
     *
     * <p>A redirect rather than a forward, so the browser lands on {@code /login} with a fresh token
     * in the page. Forwarding would re-render the form inside the failed POST, and the second attempt
     * would fail for the same reason as the first.
     */
    private static AccessDeniedHandler staleFormOr403() {
        AccessDeniedHandlerImpl refuse = new AccessDeniedHandlerImpl();
        refuse.setErrorPage("/error/403");
        return (request, response, denied) -> {
            Authentication who = SecurityContextHolder.getContext().getAuthentication();
            boolean anonymous = who == null || !who.isAuthenticated()
                    || who instanceof AnonymousAuthenticationToken;
            if (anonymous) {
                response.sendRedirect(request.getContextPath() + "/login?expired");
                return;
            }
            refuse.handle(request, response, denied);
        };
    }

    @Bean
    SecurityFilterChain filterChain(
            HttpSecurity http,
            LoginThrottleFilter loginThrottleFilter,
            LanguageAwareAuthenticationSuccessHandler successHandler)
            throws Exception {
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
                        .requestMatchers(
                                "/login", "/login/throttled", "/register",
                                "/webhooks/strava",
                                "/css/**", "/js/**", "/vendor/**", "/fonts/**", "/img/**",
                                "/favicon.ico", "/error/**")
                        .permitAll()
                        .anyRequest().authenticated())
                // Strava cannot know our session CSRF token. This exception is deliberately
                // limited to its machine callback; every browser endpoint remains protected.
                .csrf(csrf -> csrf.ignoringRequestMatchers("/webhooks/strava"))
                .formLogin(form -> form
                        .loginPage("/login")
                        // The handler applies the athlete's saved UI language, then forwards to the
                        // originally requested page (or the dashboard).
                        .successHandler(successHandler)
                        .failureUrl("/login?error")
                        .permitAll())
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .logoutSuccessUrl("/login?loggedOut")
                        .invalidateHttpSession(true)
                        .deleteCookies("JSESSIONID"))
                // A stale sign-in form is a retry, not a dead end.
                //
                // Reported from production: "a volte quando accedi mi porta su questa pagina" -
                // Accesso negato - "dopodiché premendo torna alla dashboard chiede di reinserire le
                // credenziali". Both halves are the same event. The sign-in page carries a CSRF token
                // belonging to a session; when that session is gone - it expired, or the server
                // restarted, which on this deployment happens on every release - posting the form
                // fails the CSRF check, and an access denied for an anonymous visitor was being
                // rendered as a 403 page with no way forward. The button on it goes to the
                // dashboard, which is authenticated, so it lands back on sign-in: hence "it asks for
                // my credentials again".
                //
                // The rule is about WHO is being refused, not about which URL. An anonymous refusal
                // is somebody who needs to sign in and is sent to do it, with the reason. A refusal
                // for somebody already signed in is a real 403 - a page that is not theirs - and it
                // still renders as one.
                .exceptionHandling(handling -> handling.accessDeniedHandler(staleFormOr403()))
                .sessionManagement(session -> session
                        // A brand-new session id is issued at login, so a session fixed by an
                        // attacker before login becomes worthless. This is Spring's default;
                        // stated explicitly so it reads as a decision, not an accident.
                        .sessionFixation(fixation -> fixation.migrateSession())
                        // The same event arriving by the other door: a cookie for a session the
                        // server no longer has. Without this it is a silent new session and the
                        // athlete is left wondering why they were signed out.
                        .invalidSessionUrl("/login?expired")
                        .maximumSessions(3))
                .headers(headers -> headers
                        .contentSecurityPolicy(csp -> csp.policyDirectives(CONTENT_SECURITY_POLICY))
                        .httpStrictTransportSecurity(hsts -> hsts
                                .maxAgeInSeconds(31_536_000)
                                .includeSubDomains(true))
                        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER))
                        .permissionsPolicy(permissions -> permissions.policy(PERMISSIONS_POLICY)))
                // Throttle runs before authentication so brute-force attempts never reach BCrypt.
                .addFilterBefore(loginThrottleFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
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
     * BCrypt at strength 12 (spec §7.2): costly enough to make cracking a stolen dump
     * uneconomical, fast enough (~200–300 ms) not to hurt login.
     *
     * <p>Wrapped in a {@link DelegatingPasswordEncoder} so hashes carry a {@code {bcrypt}} prefix.
     * That prefix is what makes a future migration to another algorithm painless: both formats can
     * coexist in the table while users are re-hashed on their next successful login.
     */
    @Bean
    PasswordEncoder passwordEncoder() {
        return new DelegatingPasswordEncoder("bcrypt", Map.of("bcrypt", new BCryptPasswordEncoder(12)));
    }
}
