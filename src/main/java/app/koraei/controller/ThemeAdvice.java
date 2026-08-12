package app.koraei.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import app.koraei.model.Accent;
import app.koraei.model.Background;
import app.koraei.model.SupportedLanguage;
import app.koraei.model.Theme;
import app.koraei.service.AthleteClock;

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
    private final AthleteClock clock;

    public ThemeAdvice(CurrentAthlete athlete, AthleteClock clock) {
        this.athlete = athlete;
        this.clock = clock;
    }

    @ModelAttribute("theme")
    public String currentTheme() {
        return athlete.profile()
                .map(profile -> profile.preferredTheme().id())
                .orElseGet(Theme.DEFAULT::id);
    }

    /**
     * The accent colour, from the same one-per-request read as the theme.
     *
     * <p>A second attribute rather than a combined one because they are two independent axes: the
     * layout writes {@code data-theme} and {@code data-accent} separately, and the stylesheet
     * overrides surfaces in one place and the accent tokens in another.
     */
    @ModelAttribute("accent")
    public String currentAccent() {
        return athlete.profile()
                .map(profile -> profile.preferredAccent().id())
                .orElseGet(Accent.DEFAULT::id);
    }

    /**
     * How strongly the background artwork is painted, from the same read again.
     *
     * <p>A third axis for the same reason the accent is a second one: it is written into its own
     * attribute, {@code data-background}, and the stylesheet dims or removes the artwork from there
     * without touching a surface or a colour.
     */
    @ModelAttribute("background")
    public String currentBackground() {
        return athlete.profile()
                .map(profile -> profile.preferredBackground().id())
                .orElseGet(Background.DEFAULT::id);
    }

    /** The three steps the background control offers, in declaration order. */
    @ModelAttribute("backgrounds")
    public Background[] backgrounds() {
        return Background.values();
    }

    /**
     * The zone this page's dates were computed in.
     *
     * <p>Written into {@code <body data-zone="…">} so app.js can notice when the browser disagrees
     * and report the athlete's real zone once. From the same one-per-request profile read as the
     * theme, so it costs nothing.
     */
    @ModelAttribute("timeZone")
    public String timeZone() {
        return clock.zoneOf(athlete.profile().orElse(null)).getId();
    }

    /**
     * The formatter every template uses to print a clock time.
     *
     * <p>{@code #temporals.format} cannot do it: it resolves an {@code Instant} against
     * {@code ZoneId.systemDefault()}, which is UTC in a container, and it re-zones a
     * {@code ZonedDateTime} to that same default rather than honouring the one attached. Either way
     * a run finished at 23:36 in Rome printed as 21:36 — on the chat, the history, the meal log and
     * the last session, two hours behind all summer.
     *
     * <p>The zone was never missing. {@link AthleteClock} has known it all along and the day
     * boundaries were already drawn with it; there was simply no way for a template to say "print
     * this one there". See {@link AthleteTimeFormat} for why it has to be a Java object rather than
     * a Thymeleaf dialect setting.
     */
    @ModelAttribute("when")
    public AthleteTimeFormat when() {
        return new AthleteTimeFormat(clock.zoneOf(athlete.profile().orElse(null)));
    }

    /**
     * The athlete's own today, for the pages that compare a date against it.
     *
     * <p>Here rather than on each controller, from the same one-per-request profile read as the
     * theme. The planned-sessions card and the agenda both ask whether a session is today, tomorrow
     * or already behind them, and every one of those answers is wrong if it is decided where the
     * server is: in Rome the server's day turns two hours early, so between midnight and two a
     * session planned for today reads as overdue.
     *
     * <p>Set for every page, not only the two that use it, because the alternative is the failure
     * this project has already had twice — a model attribute a fragment reads, present on the route
     * that was tested and absent on the one that renders the same fragment somewhere else.
     */
    @ModelAttribute("today")
    public java.time.LocalDate today() {
        return clock.today(athlete.profile().orElse(null));
    }

    /** The four swatches the selector draws, in declaration order. */
    @ModelAttribute("accents")
    public Accent[] accents() {
        return Accent.values();
    }

    /**
     * The languages the flag control offers, in declaration order.
     *
     * <p>From the enum rather than written into the layout, for the same reason the accents are: the
     * day a third language ships, the control gains a row and nobody has to remember this file.
     */
    @ModelAttribute("languages")
    public SupportedLanguage[] languages() {
        return SupportedLanguage.values();
    }

    /**
     * Where the athlete is, so the selector can send them back to the same page.
     *
     * <p>Read here rather than in the template because Thymeleaf 3.1 removed {@code #request}: the
     * expression that used to do this in a template no longer exists, and reaching for the servlet
     * API from a view was never a good idea anyway. The controller validates the value again before
     * redirecting to it — see {@code AppearanceController#safeReturnPath} — because a path that made
     * a round trip through the browser is request input, whoever put it there.
     */
    @ModelAttribute("currentPath")
    public String currentPath(HttpServletRequest request) {
        return request.getRequestURI();
    }
}
