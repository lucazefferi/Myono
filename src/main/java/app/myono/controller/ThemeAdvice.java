package app.myono.controller;

import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import app.myono.model.Accent;
import app.myono.model.LookStyle;
import app.myono.model.Theme;
import app.myono.service.AthleteClock;
import app.myono.util.LookCookie;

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

    /**
     * Leaves the athlete's look in the browser, so the pages before sign-in wear it too.
     *
     * <p>"Quando faccio logout e quando vado nella pagina di login devo mantenere lo stesso tema che
     * avevo selezionato." Signing out ends on the vetrina and the sign-in form has no account to
     * read a preference from, so both went back to the default — somebody who had chosen the light
     * theme was answered with a black page the moment they left, and again the moment they came
     * back.
     *
     * <p>Written here rather than where the selector posts, because the selector is not the only way
     * to have a theme: most athletes never touch it and wear what their profile says. This runs on
     * every rendered page, so the cookie exists from the first one, and it is rewritten only when it
     * disagrees with the profile — a Set-Cookie on every request would be noise in every response.
     *
     * <p>Void, and its own method: a model attribute that also had a side effect would be a method
     * whose name explains half of what it does.
     */
    @ModelAttribute
    public void rememberTheLook(HttpServletRequest request, HttpServletResponse response) {
        athlete.profile().ifPresent(profile -> {
            Optional<LookCookie.Look> stored = LookCookie.read(request);
            boolean agrees = stored
                    .filter(look -> look.theme() == profile.preferredTheme()
                            && look.accent() == profile.preferredAccent())
                    .isPresent();
            if (!agrees) {
                LookCookie.write(response, profile.preferredTheme(), profile.preferredAccent());
            }
        });
    }

    /**
     * The theme: the athlete's, or — when nobody is signed in — the one this browser last wore.
     *
     * <p>The fallback is what makes the sign-up form keep the look somebody chose while they were signed
     * in. Failing that, the default: a browser that has never been here gets the brand's own dark. The
     * sign-in page and the vetrina do not wear it: since 09/11 they are always magenta and cyan (Luca:
     * «Anche questa pagina deve avere colore vincolato magenta ciano»), the sign-in page by writing the
     * default accent over this one in {@code AuthController.loginPage}, the vetrina in its own sheet.
     */
    @ModelAttribute("theme")
    public String currentTheme(HttpServletRequest request) {
        return athlete.profile()
                .map(profile -> profile.preferredTheme().id())
                .or(() -> LookCookie.read(request).map(look -> look.theme().id()))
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
    public String currentAccent(HttpServletRequest request) {
        return athlete.profile()
                .map(profile -> profile.preferredAccent().id())
                .or(() -> LookCookie.read(request).map(look -> look.accent().id()))
                .orElseGet(Accent.DEFAULT::id);
    }

    /**
     * Bento or Galassia, written into {@code <html data-style="…">} beside the accent: two axes, two attributes.
     *
     * <p>Only from the profile. The pages before sign-in are drawn in the default, Galassia since 28/11 ({@link
     * LookStyle#DEFAULT}): the sign-in page and the vetrina wear the brand's fixed colours anyway, and the cookie that carries
     * the palette there (LookCookie) stays two ids - a third would change a format that browsers already hold for a year,
     * for pages that show no ring and no coach.
     */
    @ModelAttribute("style")
    public String currentStyle() {
        return athlete.profile()
                .map(profile -> profile.preferredStyle().id())
                .orElseGet(LookStyle.DEFAULT::id);
    }

    /** The two styles the selector offers, in declaration order. */
    @ModelAttribute("styles")
    public LookStyle[] styles() {
        return LookStyle.values();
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
     * La nota fissa sotto i testi del coach (01/12, Luca: «sempre», «interessa tutelarci legalmente»), nella lingua della
     * pagina, per i template che mostrano un testo salvato prima che la nota ci fosse: oggi la lettura di un referto. Il
     * testo è la costante di {@link app.myono.service.CoachTopicPolicy#diagnosisNote}, mai una copia in un file di messaggi.
     */
    @ModelAttribute("coachNote")
    public String coachNote() {
        return app.myono.service.CoachTopicPolicy.diagnosisNote(app.myono.model.SupportedLanguage.fromTagOrDefault(
                org.springframework.context.i18n.LocaleContextHolder.getLocale().getLanguage()));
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
        return new AthleteTimeFormat(clock.zoneOf(athlete.profile().orElse(null)),
                org.springframework.context.i18n.LocaleContextHolder.getLocale());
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
