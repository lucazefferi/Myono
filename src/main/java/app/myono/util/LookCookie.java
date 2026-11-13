package app.myono.util;

import java.util.Optional;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import app.myono.model.Accent;
import app.myono.model.Theme;

/**
 * The look an athlete last chose, remembered by the browser so the pages before sign-in wear it too.
 *
 * <p>Since 09/11 that means the sign-up form (its colour picker starts from it) and the pages rendered without the
 * database; the sign-in page and the vetrina are always the brand's magenta and cyan
 * ({@code AuthController.loginPage}).
 *
 * <p>"Quando faccio logout e quando vado nella pagina di login devo mantenere lo stesso tema che
 * avevo selezionato, può essere utile farlo con un parametro in URL?" — a parameter survives exactly
 * one hop. It would have to be threaded onto every link that leaves the sign-in page (register, back
 * to the vetrina, the notice), it shows in the address bar, and it travels into any link somebody
 * copies out of it. Miss one link and the page goes dark again mid-flow, which is the defect the
 * parameter was there to fix.
 *
 * <p>A cookie is what a browser has for exactly this. It costs no script, survives every navigation
 * and the sign-out redirect, and the pages that read it already know how to paint from a theme and
 * an accent: the layout writes both into the opening tag, as it does for a signed-in athlete. The
 * only difference is where the two values came from.
 *
 * <p><b>Nothing personal goes in it.</b> Two ids out of two fixed sets — {@code dark.tiffany} — and
 * that is why it needs no consent banner: it is the preference the person just expressed, stored so
 * it can be honoured. HttpOnly because only the server reads it; and a value that came back from a
 * browser is request input, so both halves are matched against their enums and anything else is
 * dropped rather than reflected into the page.
 */
public final class LookCookie {

    /** Not "theme": it carries the accent too, and a name that lies is a name somebody trusts. */
    public static final String NAME = "myono_look";

    /**
     * The name it had until the app changed its own, on 12/11. Read when the new one is missing - or the rename
     * would have put everybody back on the default palette - and replaced the first time a signed-in athlete is
     * seen with it ({@link #onlyUnderTheOldName}). A cookie of that day lasts a year: the name leaves the code after it.
     */
    static final String NAME_BEFORE = "hybrx_look";

    /**
     * Half a year. It is a preference, not a session: a phone picked up after the summer should look the same. A year
     * until 13/11, when SpotBugs (COOKIE_PERSISTENT) asked for less; the page writes it again whenever it disagrees with
     * the profile, so one that has expired comes back on the next page a signed-in athlete opens.
     */
    private static final int HALF_A_YEAR = 180 * 24 * 60 * 60;

    private LookCookie() {}

    /** Theme and accent, or empty when the browser has none or its palette is not one of ours. */
    public static Optional<Look> read(HttpServletRequest request) {
        if (request.getCookies() == null) {
            return Optional.empty();
        }
        Cookie cookie = named(request, NAME);
        if (cookie == null) {
            cookie = named(request, NAME_BEFORE);
        }
        if (cookie != null) {
            String[] halves = String.valueOf(cookie.getValue()).split("\\.", 2);
            if (halves.length != 2) {
                return Optional.empty();
            }
            Accent accent = Accent.fromId(halves[1]).orElse(null);
            // The theme half is still written (the ones written before 13/11 are a year long, and have it) but no longer read: the
            // ground belongs to the palette, and a cookie from before 29/09 may still say «light», which is gone (03/10).
            return accent == null
                    ? Optional.empty()
                    : Optional.of(new Look(accent.theme(), accent));
        }
        return Optional.empty();
    }

    /** Whether the browser still carries the look under the name of before 12/11, and not under today's. */
    public static boolean onlyUnderTheOldName(HttpServletRequest request) {
        return request.getCookies() != null && named(request, NAME) == null && named(request, NAME_BEFORE) != null;
    }

    /**
     * Tells the browser to drop the cookie with the old name: the look has just been written under the new one. Secure
     * always, not from the configuration (13/11, SpotBugs INSECURE_COOKIE): a cookie that only deletes carries nothing.
     * On a plain-http origin other than localhost the browser drops a Secure cookie, so there the old name stays; the
     * new one wins anyway when the look is read.
     */
    public static void forgetTheOldName(HttpServletResponse response) {
        Cookie gone = new Cookie(NAME_BEFORE, "");
        gone.setPath("/");
        gone.setMaxAge(0);
        gone.setHttpOnly(true);
        gone.setSecure(true);
        gone.setAttribute("SameSite", "Lax");
        response.addCookie(gone);
    }

    private static Cookie named(HttpServletRequest request, String name) {
        for (Cookie cookie : request.getCookies()) {
            if (name.equals(cookie.getName())) {
                return cookie;
            }
        }
        return null;
    }

    /** Writes the look, replacing whatever was there. */
    public static void write(
            HttpServletResponse response, Theme theme, Accent accent) {
        Cookie cookie = new Cookie(NAME, theme.id() + "." + accent.id());
        cookie.setPath("/");
        cookie.setMaxAge(HALF_A_YEAR);
        cookie.setHttpOnly(true);
        // Secure always (13/11, SpotBugs INSECURE_COOKIE), like the cookie that forgets the old name: over plain http, on
        // a computer of whoever develops, the look is just not remembered.
        cookie.setSecure(true);
        cookie.setAttribute("SameSite", "Lax");
        response.addCookie(cookie);
    }

    /** What the browser remembered. */
    public record Look(Theme theme, Accent accent) {}
}
