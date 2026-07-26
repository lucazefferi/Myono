package app.koraei.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import app.koraei.model.Theme;
import app.koraei.security.CurrentUserProvider;
import app.koraei.service.UserService;

/**
 * Puts the signed-in athlete's colour theme into the model of every rendered page.
 *
 * <p>The layout writes it into {@code <html data-theme="…">}, and the whole stylesheet keys off
 * that one attribute. Doing it server-side is deliberate: a theme applied by JavaScript after the
 * page has painted gives a white flash on a dark theme, or a black flash on a light one, on every
 * navigation. Rendered into the opening tag, the right colours are there from the first pixel —
 * and it still works with scripts blocked.
 *
 * <p>Anonymous pages (sign-in, registration) get the default theme; there is no account to read a
 * preference from yet.
 *
 * <p>Restricted to {@code @Controller} so the JSON endpoints never pay for a model attribute they
 * do not render.
 *
 * <p>The cost is one primary-key read per page, and that is a deliberate choice over caching it: a
 * cache would need invalidating whenever the athlete changes the setting, and getting that wrong
 * means someone flips the switch and nothing happens — a worse bug than a cheap indexed lookup.
 */
@ControllerAdvice(annotations = Controller.class)
public class ThemeAdvice {

    private final CurrentUserProvider currentUser;
    private final UserService users;

    public ThemeAdvice(CurrentUserProvider currentUser, UserService users) {
        this.currentUser = currentUser;
        this.users = users;
    }

    @ModelAttribute("theme")
    public String currentTheme() {
        return currentUser.find()
                .map(user -> users.getPreferredTheme(user.id()).id())
                .orElseGet(Theme.DEFAULT::id);
    }
}
