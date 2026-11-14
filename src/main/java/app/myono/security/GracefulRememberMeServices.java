package app.myono.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Base64;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.authentication.rememberme.CookieTheftException;
import org.springframework.security.web.authentication.rememberme.InvalidCookieException;
import org.springframework.security.web.authentication.rememberme.PersistentRememberMeToken;
import org.springframework.security.web.authentication.rememberme.PersistentTokenBasedRememberMeServices;
import org.springframework.security.web.authentication.rememberme.PersistentTokenRepository;
import org.springframework.security.web.authentication.rememberme.RememberMeAuthenticationException;
import org.springframework.security.web.util.matcher.RequestMatcher;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * The remembered device, with a few seconds of patience for the token it has just replaced.
 *
 * <p><b>Scan S-057, seen in production.</b> When the session has expired and a page fires several
 * requests at once, the first one rotates the remember-me token and the others arrive with the old
 * one. Spring reads that as a stolen cookie: it deletes every token of the athlete, on every device,
 * and throws - and the exception reached the servlet as a 500. Not a theft, a race.
 *
 * <p>So the token that was replaced is still accepted for {@link #GRACE}, for the same device's
 * requests that were already on their way - as long as its series still exists: a device signed out,
 * or a password changed, is not a request in flight (scan S-112). And a real mismatch after that is
 * still treated as theft - all the tokens go, as before - but the athlete lands on the sign-in page
 * instead of an error.
 */
public class GracefulRememberMeServices extends PersistentTokenBasedRememberMeServices {

    /** The cookie's name: of ours, so that a cookie jar says whose it is and not what it is. */
    public static final String COOKIE = "myono-remember";

    /**
     * The name it had until the app changed its own, on 12/11. Still read when the new one is missing, so that
     * nobody is signed out by a rename, and thrown away the first time it is seen (see {@link #forgetTheOldName}).
     * It leaves the code when the cookies of that day have expired: thirty days after the release.
     */
    public static final String COOKIE_BEFORE = "hybrx-remember";

    /** Long enough for a page's requests in flight; short enough that a copied cookie is stale. */
    static final Duration GRACE = Duration.ofSeconds(30);

    /** What a series held just before it was rotated. */
    private record Replaced(String previousValue, String username) {
    }

    private final PersistentTokenRepository tokens;
    private final Cache<String, Replaced> justReplaced = Caffeine.newBuilder()
            .maximumSize(10_000)
            .expireAfterWrite(GRACE)
            .build();

    /** Where the cookie is not read at all: the files of {@code static/} ({@link #notOn}). None until it is set. */
    private RequestMatcher skipped = request -> false;

    public GracefulRememberMeServices(String key, UserDetailsService users,
            PersistentTokenRepository tokens) {
        super(key, users, tokens);
        this.tokens = tokens;
    }

    /**
     * The requests on which a remembered device is not looked up: {@code SecurityConfig.staticFiles()}.
     *
     * <p>14/11: the security chain runs on every request, statics included, and an anonymous request with the cookie
     * went to the database on each - two reads of the series (ours below and Spring's) and the athlete - for a
     * stylesheet, whose content is the same for everybody. A forged cookie on {@code /css/app.css} in a loop was a
     * stream of queries on a pool of ten that the page never needed.
     */
    public void notOn(RequestMatcher requests) {
        this.skipped = requests;
    }

    /**
     * Nothing on the static files ({@link #notOn}), and the rest as Spring does it. The athlete is signed in by the page
     * that loads them, which is not a static file.
     */
    @Override
    public org.springframework.security.core.Authentication autoLogin(HttpServletRequest request,
            HttpServletResponse response) {
        if (skipped.matches(request)) {
            return null;
        }
        return super.autoLogin(request, response);
    }

    /**
     * Whether a part of the cookie can be one this application wrote: Spring writes the series and the token as the
     * Base64 of {@link #DEFAULT_SERIES_LENGTH} and {@link #DEFAULT_TOKEN_LENGTH} random bytes, and nothing else. A
     * value of any other shape is refused before the database is asked about it (14/11).
     */
    static boolean couldBeOurs(String part, int bytes) {
        if (part == null || part.length() != Base64.getEncoder().encodeToString(new byte[bytes]).length()) {
            return false;
        }
        try {
            return Base64.getDecoder().decode(part).length == bytes;
        } catch (IllegalArgumentException notBase64) {
            return false;
        }
    }

    /**
     * The shape, the grace, and then Spring's own check.
     *
     * <p><b>The shape first</b> (14/11): two parts, each the Base64 of sixteen random bytes. Anything else is not a
     * cookie of ours, and is refused like Spring refuses a malformed one - the cookie is cleared, nobody is signed in -
     * without a query. And <b>one read of the series, not two</b>: a series the table does not have is refused here, as
     * Spring would refuse it after reading it again.
     *
     * <p>The series is read first and the grace applies only while it still exists, for the same
     * athlete (scan S-112). The memory of the replaced value is not the authority: signing out or
     * changing the password deletes the series, and a value just replaced used to get in from the
     * memory alone for the rest of its thirty seconds - which is exactly the window in which somebody
     * who has noticed a stolen cookie changes their password.
     */
    @Override
    protected UserDetails processAutoLoginCookie(String[] cookieTokens, HttpServletRequest request,
            HttpServletResponse response) {
        if (cookieTokens.length != 2 || !couldBeOurs(cookieTokens[0], DEFAULT_SERIES_LENGTH)
                || !couldBeOurs(cookieTokens[1], DEFAULT_TOKEN_LENGTH)) {
            throw new InvalidCookieException("remember-me cookie not in the shape this application writes");
        }
        PersistentRememberMeToken current = tokens.getTokenForSeries(cookieTokens[0]);
        if (current == null) {
            throw new RememberMeAuthenticationException("no persistent token for this series");
        }
        Replaced replaced = justReplaced.getIfPresent(current.getSeries());
        if (replaced != null && replaced.username().equals(current.getUsername())
                && same(replaced.previousValue(), cookieTokens[1])) {
            // A request that left before the rotation: the same device, not a thief. No new
            // rotation, or the next request in flight would be the one that looks stolen.
            return getUserDetailsService().loadUserByUsername(replaced.username());
        }
        try {
            UserDetails user = super.processAutoLoginCookie(cookieTokens, request, response);
            justReplaced.put(current.getSeries(), new Replaced(current.getTokenValue(), current.getUsername()));
            return user;
        } catch (CookieTheftException theft) {
            // The tokens are already gone, which is right for a real theft. What is not right is the
            // 500: an invalid cookie is cleared and the athlete is simply not signed in.
            throw new InvalidCookieException("remember-me token reused outside the grace period");
        }
    }

    /**
     * Whose remembered device sent this request, read and not used: the cookie checked against the table as
     * {@link #processAutoLoginCookie} would check it, and nothing rotated, written or cleared (14/11).
     *
     * <p>For {@code UploadGate}, which runs before the remember-me filter because the CSRF check that comes first reads
     * the body of a multipart. An athlete whose session had expired, with «Mantieni l'accesso», sent a photo and lost it
     * to the sign-in page - the page read «La sessione è scaduta» while the device was remembered (revisione del lotto
     * B). Read only, because a second {@code autoLogin} on the same request would rotate the token twice, and the
     * second rotation looks like a theft. The remember-me filter signs the athlete in after it, once.
     *
     * @return the username of the series, when the cookie is one of ours, its series exists and has not expired, and its
     *     token is the current one or the one just replaced ({@link #GRACE}); empty otherwise, without an exception
     */
    public java.util.Optional<String> rememberedUsername(HttpServletRequest request) {
        String cookie = extractRememberMeCookie(request);
        if (cookie == null || cookie.isEmpty()) {
            return java.util.Optional.empty();
        }
        String[] parts;
        try {
            parts = decodeCookie(cookie);
        } catch (InvalidCookieException notOurs) {
            return java.util.Optional.empty();
        }
        if (parts.length != 2 || !couldBeOurs(parts[0], DEFAULT_SERIES_LENGTH)
                || !couldBeOurs(parts[1], DEFAULT_TOKEN_LENGTH)) {
            return java.util.Optional.empty();
        }
        PersistentRememberMeToken current = tokens.getTokenForSeries(parts[0]);
        if (current == null
                || current.getDate().getTime() + getTokenValiditySeconds() * 1000L < System.currentTimeMillis()) {
            return java.util.Optional.empty();
        }
        if (same(current.getTokenValue(), parts[1])) {
            return java.util.Optional.of(current.getUsername());
        }
        Replaced replaced = justReplaced.getIfPresent(current.getSeries());
        if (replaced != null && replaced.username().equals(current.getUsername())
                && same(replaced.previousValue(), parts[1])) {
            return java.util.Optional.of(current.getUsername());
        }
        return java.util.Optional.empty();
    }

    /** The cookie under its name, or - for a browser that was last here before 12/11 - under the old one. */
    @Override
    protected String extractRememberMeCookie(HttpServletRequest request) {
        String current = super.extractRememberMeCookie(request);
        if (current != null) {
            return current;
        }
        Cookie before = oldCookie(request);
        return before == null ? null : before.getValue();
    }

    @Override
    protected void setCookie(String[] cookieTokens, int maxAge, HttpServletRequest request,
            HttpServletResponse response) {
        super.setCookie(cookieTokens, maxAge, request, response);
        forgetTheOldName(request, response);
    }

    @Override
    protected void cancelCookie(HttpServletRequest request, HttpServletResponse response) {
        super.cancelCookie(request, response);
        forgetTheOldName(request, response);
    }

    /**
     * Tells the browser to drop the cookie with the old name, when it sent one.
     *
     * <p>Not tidiness. The token rotates at every entry, so an old cookie left behind keeps the value of
     * the day it was replaced; read again the day the new one is gone, it would be a token reused, which
     * is how a theft looks - and the answer to a theft is to delete the athlete's tokens on every device.
     */
    private void forgetTheOldName(HttpServletRequest request, HttpServletResponse response) {
        if (oldCookie(request) == null) {
            return;
        }
        Cookie gone = new Cookie(COOKIE_BEFORE, null);
        gone.setMaxAge(0);
        String context = request.getContextPath();
        gone.setPath(context == null || context.isEmpty() ? "/" : context);
        gone.setHttpOnly(true);
        // Secure sempre (13/11, SpotBugs): prendeva request.isSecure(), unico fra i cookie di questa classe, e un
        // cookie che cancella non porta niente. Su un'origine http che non sia localhost il browser lo scarta, e il nome
        // vecchio resta: il nuovo vince comunque in lettura (extractRememberMeCookie).
        gone.setSecure(true);
        gone.setAttribute("SameSite", "Lax");
        response.addCookie(gone);
    }

    private static Cookie oldCookie(HttpServletRequest request) {
        if (request.getCookies() == null) {
            return null;
        }
        for (Cookie cookie : request.getCookies()) {
            if (COOKIE_BEFORE.equals(cookie.getName())) {
                return cookie;
            }
        }
        return null;
    }

    private static boolean same(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }
}
