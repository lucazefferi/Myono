package app.myono.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.authentication.rememberme.CookieTheftException;
import org.springframework.security.web.authentication.rememberme.InvalidCookieException;
import org.springframework.security.web.authentication.rememberme.PersistentRememberMeToken;
import org.springframework.security.web.authentication.rememberme.PersistentTokenBasedRememberMeServices;
import org.springframework.security.web.authentication.rememberme.PersistentTokenRepository;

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

    public GracefulRememberMeServices(String key, UserDetailsService users,
            PersistentTokenRepository tokens) {
        super(key, users, tokens);
        this.tokens = tokens;
    }

    /**
     * The grace, and then Spring's own check.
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
        PersistentRememberMeToken current =
                cookieTokens.length == 2 ? tokens.getTokenForSeries(cookieTokens[0]) : null;
        if (current != null) {
            Replaced replaced = justReplaced.getIfPresent(current.getSeries());
            if (replaced != null && replaced.username().equals(current.getUsername())
                    && same(replaced.previousValue(), cookieTokens[1])) {
                // A request that left before the rotation: the same device, not a thief. No new
                // rotation, or the next request in flight would be the one that looks stolen.
                return getUserDetailsService().loadUserByUsername(replaced.username());
            }
        }
        try {
            UserDetails user = super.processAutoLoginCookie(cookieTokens, request, response);
            if (current != null) {
                justReplaced.put(current.getSeries(),
                        new Replaced(current.getTokenValue(), current.getUsername()));
            }
            return user;
        } catch (CookieTheftException theft) {
            // The tokens are already gone, which is right for a real theft. What is not right is the
            // 500: an invalid cookie is cleared and the athlete is simply not signed in.
            throw new InvalidCookieException("remember-me token reused outside the grace period");
        }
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
