package app.hybrx.security;



import app.hybrx.util.ClientIpResolver;
import app.hybrx.util.RateLimiter;

import java.io.IOException;
import java.time.Duration;
import java.util.Locale;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;


/**
 * Throttles login attempts before authentication happens (spec §7.2, §7.9).
 *
 * <p>Three limits apply together: a tight one per (IP, email) pair that stops password guessing
 * against one account, a looser one per IP that stops credential stuffing spread across many
 * accounts, and one per account from anywhere, which stops the same guessing spread across many
 * addresses. An IPv6 address counts as its /64. Each alone leaves an obvious way around.
 *
 * <p>Note this deliberately protects the endpoint rather than making the password hash cheaper:
 * BCrypt stays at strength 12 and the flood is stopped here instead.
 *
 * <p>And the visits to the two public forms, counted per network before the form is drawn: each one
 * opens a session (scan S-202, {@link #PAGE_VIEWS_PER_MINUTE}).
 */
@Component
public class LoginThrottleFilter extends OncePerRequestFilter {

    private static final Logger securityLog = LoggerFactory.getLogger("SECURITY");
    private static final String LOGIN_PATH = "/login";

    /** Where a refused attempt is forwarded, to be drawn as the sign-in page. See {@code refuse}. */
    private static final String THROTTLED_VIEW = "/login/throttled";
    private static final Duration WINDOW = Duration.ofMinutes(1);
    /** Attempts one account may take, from anywhere, in {@link #ACCOUNT_WINDOW}. */
    static final int PER_ACCOUNT = 20;
    static final Duration ACCOUNT_WINDOW = Duration.ofMinutes(15);

    private final RateLimiter rateLimiter;
    private final ClientIpResolver clientIpResolver;
    private final long perIpAndEmail;
    private final long perIp;

    public LoginThrottleFilter(
            RateLimiter rateLimiter,
            ClientIpResolver clientIpResolver,
            @Value("${app.ratelimit.login-per-minute-per-ip-email:5}") long perIpAndEmail,
            @Value("${app.ratelimit.login-per-minute-per-ip:30}") long perIp) {
        this.rateLimiter = rateLimiter;
        this.clientIpResolver = clientIpResolver;
        this.perIpAndEmail = perIpAndEmail;
        this.perIp = perIp;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        if (isAFirstVisitToAPublicForm(request)) {
            String network = ClientIpResolver.networkOf(clientIpResolver.resolve(request));
            if (!rateLimiter.tryConsume("form-page:" + network, PAGE_VIEWS_PER_MINUTE, WINDOW)) {
                refuseTheVisit(response);
                return;
            }
        }
        if (!isLoginSubmission(request)) {
            chain.doFilter(request, response);
            return;
        }

        String ip = clientIpResolver.resolve(request);
        String email = normalizedEmail(request.getParameter("username"));

        // Non-short-circuit '&': both buckets must be charged for this attempt, otherwise an
        // attacker who trips the first limit would stop consuming tokens from the second.
        // A third bucket for the account alone: with only the two above, whoever has many addresses
        // - a botnet, or one IPv6 /64, which holds billions - tried five passwords a minute per
        // address against one account with no ceiling overall (scan S-025). The price is that an
        // attacker can hold one account's sign-in for a quarter of an hour; the alternative was an
        // account that could be guessed.
        //
        // The account is named in the keys by its pseudonym, never by what was typed: the keys live
        // for two hours, refused attempts included, and a form may carry a 2 MB username. Keyed by
        // the text itself, three hundred such attempts filled the heap and stopped the process
        // without an account (scan S-087). The pseudonym is fixed-length and still one per address.
        String network = ClientIpResolver.networkOf(ip);
        String account = pseudonym(email);
        boolean allowed = rateLimiter.tryConsume("login:ip:" + network, perIp, WINDOW)
                & rateLimiter.tryConsume("login:ip-email:" + network + "|" + account, perIpAndEmail, WINDOW)
                & rateLimiter.tryConsume("login:account:" + account, PER_ACCOUNT, ACCOUNT_WINDOW);

        if (!allowed) {
            // Audit trail carries the IP but never the submitted password (spec §7.10).
            securityLog.warn("Login rate limit exceeded ip={} emailHash={}", ip, account);
            refuse(request, response);
            return;
        }

        chain.doFilter(request, response);
    }

    /**
     * A salt generated once per process, so the pseudonym below cannot be reversed by hashing a
     * guessed address - not by us, not by whoever reads the log.
     */
    private static final byte[] LOG_SALT = new byte[16];

    static {
        new java.security.SecureRandom().nextBytes(LOG_SALT);
    }

    /**
     * The address as it may appear in a log line, and as the limiter's buckets name it: a salted
     * SHA-256, truncated to sixteen hex digits whatever was typed (scan S-087).
     *
     * <p>It was {@code String.hashCode()}: 32 bits, no salt, reversible by a multiplication - a
     * field named "hash" that let anybody reading the log confirm that a named person has an
     * account. Security audit of September 2026, B-3. Salted per process, so the same address
     * still lines up within one run of the application (which is what a rate-limit log needs) and
     * lines up with nothing across runs or against a guess.
     */
    static String pseudonym(String email) {
        try {
            var digest = java.security.MessageDigest.getInstance("SHA-256");
            digest.update(LOG_SALT);
            byte[] hash = digest.digest(email.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(hash, 0, 8);
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is part of every JDK", impossible);
        }
    }

    /**
     * Refuses the attempt, and gives the person something they can read.
     *
     * <p>This used to write one line of {@code text/plain}: an unstyled English sentence on a white
     * page, in an application whose athlete had chosen Italian, with no way back to the form except
     * the browser's back button. Somebody who mistypes their password four times is overwhelmingly
     * likely to be the account's owner having a bad morning, and what they got looked like the site
     * was broken. It was reported as exactly that.
     *
     * <p>Still a 429, and still refused before authentication: the status is what monitoring and the
     * security log key on, and none of that changes. Only what the browser draws does — the sign-in
     * page, in their language, with the reason on it.
     *
     * <p>A forward rather than a redirect, for two reasons. A redirect would turn the refusal into a
     * 302 and lose the status; and the reason for the refusal would have to travel in the URL, where
     * it would survive bookmarking and reload into a message about something that is no longer true.
     *
     * <p>The forward goes to its own path because the dispatcher keeps the method: this is a POST,
     * and the sign-in page is a {@code @GetMapping}. {@code Retry-After} says how long in the one
     * place a machine will look for it.
     */
    private void refuse(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setHeader("Retry-After", String.valueOf(WINDOW.toSeconds()));
        request.getRequestDispatcher(THROTTLED_VIEW).forward(request, response);
    }

    /**
     * Visits without a session a network may make to the two public forms in a minute.
     *
     * <p>Scan S-202: the CSRF token of the two forms lives in the session - and stays there, decided
     * on 24/09 - so drawing a form opens one, and a thousand GETs to {@code /login} were a thousand
     * sessions and 2.5 MB held for half an hour. A person loads the page a few times; thirty a
     * minute is a script. Counted per network, like every limit on a stranger, and only without a
     * session: whoever already has one reloads for free.
     *
     * <p>And only these visits may open one: {@link FormTokens} asks {@link #isAFirstVisitToAPublicForm}
     * before keeping a token in a new session. Counting the {@code GET}s was not enough while every page that
     * draws the layout opened its own - {@code HEAD /login}, {@code /login/throttled}, the error pages -
     * uncounted (giro 10, 03/10).
     */
    static final int PAGE_VIEWS_PER_MINUTE = 30;

    /** The two public pages that draw a form, and so open a session to hold its token. */
    private static final java.util.Set<String> PUBLIC_FORMS = java.util.Set.of(LOGIN_PATH, "/register");

    /**
     * A visit with no session that draws one of the two public forms: what is counted here, and the only
     * request a CSRF token may open a session for ({@link FormTokens}). One predicate for both, so the pages
     * that open a session and the pages that are counted cannot drift apart.
     */
    static boolean isAFirstVisitToAPublicForm(HttpServletRequest request) {
        return HttpMethod.GET.matches(request.getMethod()) && request.getSession(false) == null
                && PUBLIC_FORMS.contains(UrlPathHelper.defaultInstance.getPathWithinApplication(request));
    }

    /**
     * A 429 written here, in a few words, and not the sign-in page: drawing the page is what opens
     * the session, and a refusal that opened one would be the defect it refuses.
     */
    private void refuseTheVisit(HttpServletResponse response) throws IOException {
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setHeader("Retry-After", String.valueOf(WINDOW.toSeconds()));
        response.setContentType("text/plain;charset=UTF-8");
        response.getWriter().write("Troppe richieste, riprova fra un minuto. / Too many requests, "
                + "try again in a minute.");
    }

    /**
     * Whether this is the sign-in form being submitted.
     *
     * <p>The path is taken as the path <em>within the application</em> rather than from
     * {@code getServletPath()}, and that is not a tidy-up: the old comparison worked in a container
     * and silently did nothing under MockMvc, which sets the request URI and leaves the servlet path
     * empty. So the throttle protected production while the one test that could have proved it —
     * {@code RegistrationIT.throttlesRepeatedLoginFailures} — watched every attempt sail past and
     * reported the sixth as allowed.
     *
     * <p>A filter that behaves differently depending on who is calling it cannot be tested, and a
     * security control that cannot be tested is one nobody can say is still working. This shape is
     * the same in both, and it keeps working under a context path, which the servlet path also did.
     */
    private boolean isLoginSubmission(HttpServletRequest request) {
        return HttpMethod.POST.matches(request.getMethod())
                && LOGIN_PATH.equals(UrlPathHelper.defaultInstance.getPathWithinApplication(request));
    }

    private String normalizedEmail(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
    }
}
