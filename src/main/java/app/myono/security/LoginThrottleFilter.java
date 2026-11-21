package app.myono.security;



import app.myono.exception.ServerBusyException;
import app.myono.util.ClientIpResolver;
import app.myono.util.RateLimiter;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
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
 * <p>Four limits apply together: a tight one per (network, email) pair that stops password guessing
 * against one account, a looser one per network that stops credential stuffing spread across many
 * accounts, a wider one per IPv6 /48 ({@link #PER_SITE}) that stops the same spread across the /64s of one
 * site, and one per account from anywhere, which stops the same guessing spread across many
 * addresses. An IPv6 address counts as its /64. Each alone leaves an obvious way around.
 *
 * <p>Note this deliberately protects the endpoint rather than making the password hash cheaper:
 * BCrypt stays at strength 12 and the flood is stopped here instead - and, since 14/11, the hashing that gets
 * through waits for the one slot of {@link BoundedPasswordEncoder}. A sign-in the slot refuses is answered here
 * ({@link #answerBusy}), because the password is checked by the filter after this one, before any controller.
 *
 * <p>And the visits to the two public forms, counted per network before the form is drawn
 * ({@link #PAGE_VIEWS_PER_MINUTE}).
 *
 * <p>And since 21/11 a network's attempts in a quarter of an hour ({@link SignInCheck}), those past the minute's limits
 * and not counting the ones that worked: from the eleventh the form carries Cloudflare's check, and without a token
 * Cloudflare confirms the password is not looked at; past the thirtieth the network waits for the quarter to end.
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

    /**
     * Attempts a minute from one IPv6 /48 ({@code ClientIpResolver.siteOf}), all its /64s together (14/11).
     *
     * <p>Un /48 lo dà un tunnel gratuito a chiunque, e sono 65.536 reti /64: con il solo limite per rete, da un
     * /48 passavano 65.536 volte i tentativi di una rete. Trenta e non dieci, come per una rete, perché in un /48 possono
     * stare molte famiglie di uno stesso fornitore. Per IPv4 il secchio è quello della rete con un tetto più largo, e non
     * morde mai. Con il posto unico del BCrypt (circa tre calcoli al secondo, 180 al minuto), un /48 da solo ne prende al
     * più un sesto.
     */
    static final int PER_SITE = 30;

    private final RateLimiter rateLimiter;
    private final ClientIpResolver clientIpResolver;
    private final long perIpAndEmail;
    private final long perIp;
    private final SignInCheck signInCheck;

    /** The request attribute with the sentence of a refusal, when it is not «wait a minute». */
    public static final String THROTTLED_NOTICE = LoginThrottleFilter.class.getName() + ".notice";

    public LoginThrottleFilter(
            RateLimiter rateLimiter,
            ClientIpResolver clientIpResolver,
            @Value("${app.ratelimit.login-per-minute-per-ip-email:5}") long perIpAndEmail,
            @Value("${app.ratelimit.login-per-minute-per-ip:10}") long perIp,
            SignInCheck signInCheck) {
        this.rateLimiter = rateLimiter;
        this.clientIpResolver = clientIpResolver;
        this.perIpAndEmail = perIpAndEmail;
        this.perIp = perIp;
        this.signInCheck = signInCheck;
    }

    /** A bucket a request is counted in: its key, how many it holds, and its window. */
    private record Counted(String key, long capacity, Duration window) {
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        if (isAVisitToAPublicForm(request)) {
            String ip = clientIpResolver.resolve(request);
            List<Counted> visit = List.of(
                    new Counted("form-page:" + ClientIpResolver.networkOf(ip), PAGE_VIEWS_PER_MINUTE, WINDOW),
                    new Counted("form-page:site:" + ClientIpResolver.siteOf(ip), PAGE_VIEWS_PER_SITE, WINDOW));
            if (!countIn(visit).allowed()) {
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

        // Every bucket is charged for this attempt, refused or not (countIn): otherwise an attacker who trips the
        // first limit would stop consuming tokens from the others.
        // A bucket for the account alone: with only the network's, whoever has many addresses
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
        List<Counted> attempt = List.of(
                new Counted("login:ip:" + network, perIp, WINDOW),
                new Counted("login:site:" + ClientIpResolver.siteOf(ip), PER_SITE, WINDOW),
                new Counted("login:ip-email:" + network + "|" + account, perIpAndEmail, WINDOW),
                new Counted("login:account:" + account, PER_ACCOUNT, ACCOUNT_WINDOW));
        // Asked before this attempt is counted: the page drew the widget on the same question (SignInCheck.asked).
        boolean checkAsked = signInCheck.asked(network);
        RateLimiter.Answer answer = countIn(attempt);
        // The quarter counts only what got past the minute's limits (revisione del 21/11): a burst of thirty in a second
        // from a shared address - a gym, a phone operator - is the minute's to stop, and charged here it closed the
        // sign-in to the whole network for a quarter of an hour instead of a minute.
        RateLimiter.Answer quarter = answer.allowed() ? signInCheck.count(network) : RateLimiter.Answer.ALLOWED;

        if (!answer.allowed() || !quarter.allowed()) {
            // Audit trail carries the IP but never the submitted password (spec §7.10). Only the first refusal of a
            // bucket in its window (14/11): a refused attempt costs its sender nothing, and a line for each one was a
            // way to fill the log - the refusals after it say nothing the first did not.
            if (answer == RateLimiter.Answer.FIRST_REFUSAL || quarter == RateLimiter.Answer.FIRST_REFUSAL) {
                securityLog.warn("Login rate limit exceeded ip={} emailHash={} quarter={}", ip, account,
                        !quarter.allowed());
            }
            refuse(request, response, !quarter.allowed());
            return;
        }

        // Cloudflare's check, past the free attempts of the quarter (21/11): before the password, so a program that does
        // not pass it never reaches the BCrypt. A Cloudflare that does not answer lets nothing through, as on the
        // registration; the attempt stays counted.
        if (checkAsked && signInCheck.check(request.getParameter(Turnstile.FIELD), ip) != Turnstile.Result.PASSED) {
            refuseTheCheck(request, response);
            return;
        }

        try {
            chain.doFilter(request, response);
            // A sign-in that worked answers with a redirect (to the Home, or where the athlete was going), and its place
            // in the quarter comes back (revisione del 21/11): thirty athletes signing in from the same gym's wifi are not
            // thirty attempts, and the check is for the passwords that did not match. A refused one answers 401.
            if (response.getStatus() >= 300 && response.getStatus() < 400) {
                signInCheck.giveBack(network);
            }
        } catch (ServerBusyException busy) {
            // The password was never looked at: not an attempt on the account, and nobody's five a minute are spent on
            // it (14/11). The busy refusal has a limit of its own - one hashing in line per network - so giving the
            // tokens back opens nothing.
            for (Counted bucket : attempt) {
                rateLimiter.giveBack(bucket.key(), bucket.window());
            }
            signInCheck.giveBack(network);
            answerBusy(request, response);
        }
    }

    /**
     * Charges every bucket - all of them, refused or not - and says how it went: allowed when every one allowed it,
     * {@link RateLimiter.Answer#FIRST_REFUSAL} when one of the refusals is the first of its bucket in its window.
     */
    private RateLimiter.Answer countIn(List<Counted> buckets) {
        boolean allowed = true;
        boolean first = false;
        for (Counted bucket : buckets) {
            RateLimiter.Answer one = rateLimiter.consume(bucket.key(), bucket.capacity(), bucket.window());
            allowed &= one.allowed();
            first |= one == RateLimiter.Answer.FIRST_REFUSAL;
        }
        if (allowed) {
            return RateLimiter.Answer.ALLOWED;
        }
        return first ? RateLimiter.Answer.FIRST_REFUSAL : RateLimiter.Answer.REFUSED;
    }

    /**
     * A salt generated once per process, so the pseudonym below cannot be reversed by hashing a
     * guessed address - not by us, not by whoever reads the log.
     */
    private static final byte[] LOG_SALT = Randomness.bytes(16);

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
     *
     * <p>{@code quarter}: the network spent its attempts of the quarter of an hour ({@link SignInCheck#MOST}), and the
     * page says a quarter of an hour, not a minute (21/11).
     */
    private void refuse(HttpServletRequest request, HttpServletResponse response, boolean quarter)
            throws ServletException, IOException {
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setHeader("Retry-After", String.valueOf((quarter ? SignInCheck.WINDOW : WINDOW).toSeconds()));
        if (quarter) {
            request.setAttribute(THROTTLED_NOTICE, "login.throttled.quarter");
        }
        request.getRequestDispatcher(THROTTLED_VIEW).forward(request, response);
    }

    /**
     * The sign-in page again, with «Non siamo riusciti a completare la verifica di sicurezza»: a 400, the form came without
     * what it had to carry. A forward of the same POST, like every refusal here, so the address stays in its field, and
     * the page draws a new widget (a token is good once).
     */
    private static void refuseTheCheck(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        response.setStatus(HttpStatus.BAD_REQUEST.value());
        request.setAttribute(FailedLoginHandler.NOTICE, "login.failed.check");
        request.getRequestDispatcher(FailedLoginHandler.REFUSED_VIEW).forward(request, response);
    }

    /**
     * The sign-in page again, with «Troppe richieste in questo momento»: a 503 with {@code Retry-After}, the way the
     * refused attempts of {@link FailedLoginHandler} go - a forward of the same POST, so the address stays in its field.
     */
    private static void answerBusy(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        response.setStatus(HttpStatus.SERVICE_UNAVAILABLE.value());
        response.setHeader("Retry-After", String.valueOf(ServerBusyException.RETRY_AFTER.toSeconds()));
        request.setAttribute(FailedLoginHandler.NOTICE, ServerBusyException.SENTENCE);
        request.getRequestDispatcher(FailedLoginHandler.REFUSED_VIEW).forward(request, response);
    }

    /**
     * Visits a network may make to the two public forms in a minute.
     *
     * <p>Nato per la memoria (scan S-202): finché il gettone CSRF stava nella sessione, disegnare un modulo ne apriva una,
     * e mille {@code GET /login} erano mille sessioni per mezz'ora. Dal 14/11 il gettone sta in un cookie e chi non è
     * entrato non ha sessioni ({@code FormTokens}); resta il lavoro di disegnare la pagina, con il suo gettone nuovo, che
     * uno script può chiedere a raffica. Una persona carica la pagina qualche volta; trenta al minuto è uno script.
     * Contate per rete, come ogni limite sugli sconosciuti, e accanto per /48 ({@link #PAGE_VIEWS_PER_SITE}).
     */
    static final int PAGE_VIEWS_PER_MINUTE = 30;

    /** Le visite al minuto da un /48, tutte le sue reti insieme: tre reti piene, per lo stesso motivo di {@link #PER_SITE}. */
    static final int PAGE_VIEWS_PER_SITE = 90;

    /** The two public pages that draw a form. */
    private static final java.util.Set<String> PUBLIC_FORMS = java.util.Set.of(LOGIN_PATH, "/register");

    /** A {@code GET} or {@code HEAD} that draws one of the two public forms, whoever asks: what is counted here. */
    private static boolean isAVisitToAPublicForm(HttpServletRequest request) {
        return (HttpMethod.GET.matches(request.getMethod()) || HttpMethod.HEAD.matches(request.getMethod()))
                && PUBLIC_FORMS.contains(UrlPathHelper.defaultInstance.getPathWithinApplication(request));
    }

    /**
     * A 429 written here, in a few words, and not the sign-in page: drawing the page is the work the refusal is there
     * to spare.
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
