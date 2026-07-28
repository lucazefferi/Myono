package app.koraei.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import app.koraei.model.Theme;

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
 * <p>The theme now comes from {@link CurrentAthlete}, which reads the athlete's row once per
 * request and lends it to whoever else needs it. The reasoning that used to sit here — that a cache
 * would have to be invalidated when the athlete changes the setting, and a missed invalidation
 * means flipping the switch does nothing — still holds, and is exactly why the sharing is scoped to
 * one request instead of outliving it. Same single read, now shared with the setup banners and the
 * page itself rather than repeated for each.
 */
@ControllerAdvice(annotations = Controller.class)
public class ThemeAdvice {

    private final CurrentAthlete athlete;

    public ThemeAdvice(CurrentAthlete athlete) {
        this.athlete = athlete;
    }

    @ModelAttribute("theme")
    public String currentTheme() {
        return athlete.profile()
                .map(profile -> profile.preferredTheme().id())
                .orElseGet(Theme.DEFAULT::id);
    }
}
