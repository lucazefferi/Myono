package app.koraei.controller;

import app.koraei.model.Accent;
import app.koraei.model.Background;
import app.koraei.model.Theme;
import app.koraei.security.CurrentUserProvider;
import app.koraei.service.UserService;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The appearance selector in the top bar: which accent, light or dark, and how strong the background
 * artwork is.
 *
 * <p>Three values, each validated against a closed enum before anything is stored, and each written
 * into an attribute on the {@code <html>} element. That is the reason for the enums rather than free
 * strings: an unrecognised value falls back to the default and can never reach the page.
 *
 * <p>No JavaScript. Every choice is a submit button in one form, each carrying its own value —
 * so the selector works with scripts blocked, and there is no inline handler to punch a hole in the
 * Content-Security-Policy. The cost is a round trip per change, which is the right trade for a
 * setting somebody touches once.
 *
 * <p>Saved on the account rather than in a cookie, so the choice follows the athlete to their other
 * devices — the same decision as the interface language.
 */
@Controller
public class AppearanceController {

    private final UserService users;
    private final CurrentUserProvider currentUser;

    public AppearanceController(UserService users, CurrentUserProvider currentUser) {
        this.users = users;
        this.currentUser = currentUser;
    }

    /**
     * Stores the choice and returns the athlete to the page they were on.
     *
     * @param accent one of the {@link Accent} ids, or absent to leave the accent alone
     * @param theme  one of the {@link Theme} ids, or absent to leave the mode alone
     * @param background one of the {@link Background} ids, or absent to leave the artwork alone
     * @param from   the path to go back to, so changing colour does not also change page
     */
    @PostMapping("/appearance")
    public String choose(
            @RequestParam(required = false) String accent,
            @RequestParam(required = false) String theme,
            @RequestParam(required = false) String background,
            @RequestParam(required = false) String from) {

        users.updateAppearance(currentUser.get().id(),
                accent == null ? null : Accent.fromIdOrDefault(accent),
                theme == null ? null : Theme.fromIdOrDefault(theme),
                background == null ? null : Background.fromIdOrDefault(background));

        return "redirect:" + safeReturnPath(from);
    }

    /**
     * Where it is safe to send the athlete back to.
     *
     * <p>{@code from} arrives in the request, and a redirect target taken from a request is an
     * open-redirect waiting to happen: {@code //evil.example} is a protocol-relative URL that most
     * browsers follow off-site, and {@code https://evil.example} obviously does. So this accepts only
     * a path on this application — one leading slash, no scheme, no host, no control characters — and
     * sends anything else to the dashboard.
     *
     * <p>The alternative, reading the {@code Referer} header, has the same problem with the same fix
     * and is missing more often; a hidden field the page filled in is easier to reason about.
     */
    private String safeReturnPath(String from) {
        if (from == null || from.isBlank()) {
            return "/dashboard";
        }
        String path = from.strip();
        boolean local = path.startsWith("/")
                && !path.startsWith("//")
                && !path.contains("\\")
                && !path.contains(":")
                && path.chars().noneMatch(Character::isISOControl);
        return local ? path : "/dashboard";
    }
}
