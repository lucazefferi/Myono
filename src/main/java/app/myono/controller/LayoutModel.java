package app.myono.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.ModelAndView;

import app.myono.model.Accent;
import app.myono.model.LookStyle;
import app.myono.model.Theme;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.util.LookCookie;

/**
 * What the layout needs to draw a page, for the pages no handler draws: the error pages (taglio 9, D1,
 * 27/09).
 *
 * <p><b>The defect it closes.</b> The {@code @ModelAttribute} methods of the advices - {@link ThemeAdvice},
 * {@link ProfileSetupAdvice}, {@link AiAllowanceAdvice}, {@link NativeAppAdvice}, {@link SupportContactAdvice}
 * - run for a handler, not for an exception handler, and the error pages are rendered from one
 * ({@code GlobalMvcExceptionHandler}). Their model was empty: an athlete in dark tiffany who opened an
 * address that does not exist got a pink page with no theme (a light theme saw it dark), a drawer called
 * «MENU» with no photo and no «Uso di oggi», and a colour selector with one button instead of eight.
 *
 * <p><b>No copy of the logic.</b> This class calls the advices' own methods, which stay the only ones that
 * know how each value is worked out; it only decides <i>which</i> of them a page can afford.
 * <ul>
 *   <li>{@link #withoutTheDatabase} for the 500, where reading the profile may be the very thing that
 *       broke - and where, with the pool exhausted, a second read of it would double every failing
 *       request's wait (critica al piano, «D1 sul 500, niente database»). The look comes from the
 *       cookie {@link ThemeAdvice#rememberTheLook} keeps in step with the profile, the name from the
 *       principal.</li>
 *   <li>{@link #withTheAthlete} for the 404, the 403 and the other refusals: everything, as on any page,
 *       inside a {@code try} that at the first failure keeps what it had and says so in the log, with no
 *       trace - a page that says «not found» must not become a 500 because the drawer could not be
 *       filled.</li>
 * </ul>
 */
@Component
public class LayoutModel {

    private static final Logger log = LoggerFactory.getLogger(LayoutModel.class);

    private final ThemeAdvice theme;
    private final ProfileSetupAdvice setup;
    private final AiAllowanceAdvice allowance;
    private final NativeAppAdvice nativeApp;
    private final SupportContactAdvice support;
    private final CurrentUserProvider currentUser;
    private final AdminPagesAdvice adminPages;

    public LayoutModel(ThemeAdvice theme, ProfileSetupAdvice setup, AiAllowanceAdvice allowance,
            NativeAppAdvice nativeApp, SupportContactAdvice support, CurrentUserProvider currentUser,
            AdminPagesAdvice adminPages) {
        this.adminPages = adminPages;
        this.theme = theme;
        this.setup = setup;
        this.allowance = allowance;
        this.nativeApp = nativeApp;
        this.support = support;
        this.currentUser = currentUser;
    }

    /**
     * The model of an ordinary page, athlete included: theme, accent, the drawer with the name and «Uso di
     * oggi», the selector with every colour. What cannot be read is left at its default.
     */
    public ModelAndView withTheAthlete(ModelAndView page, HttpServletRequest request) {
        withoutTheDatabase(page, request);
        try {
            page.addObject("theme", theme.currentTheme(request));
            page.addObject("accent", theme.currentAccent(request));
            page.addObject("style", theme.currentStyle());
            page.addObject("timeZone", theme.timeZone());
            page.addObject("when", theme.when());
            page.addObject("today", theme.today());
            page.addObject("athlete", setup.athlete());
            page.addObject("setupBanners", setup.setupBanners(request));
            // La barra di consumo si legge qui, dentro al try (revisione del 28/11): è pigra, e letta dal template una
            // lettura fallita avrebbe fatto di «Non trovato» un errore di resa. Una lettura fallita resta senza barra.
            AiLimits limits = allowance.limits();
            page.addObject("aiLimits", limits);
            if (limits != null) {
                limits.usage();
            }
            page.addObject("aiSpend", allowance.spend());
            page.addObject("adminPages", adminPages.adminPages());
            page.addObject("newUsers", adminPages.newUsers());
        } catch (RuntimeException unreadable) {
            log.warn("Error page drawn with the layout's defaults: {}", unreadable.getClass().getSimpleName());
        }
        return page;
    }

    /**
     * The model the layout can have without a query: the look from the browser's cookie, the name from
     * the principal, the selector's colours, the path, the container, the two addresses.
     */
    public ModelAndView withoutTheDatabase(ModelAndView page, HttpServletRequest request) {
        var look = LookCookie.read(request);
        page.addObject("theme", look.map(it -> it.theme().id()).orElseGet(Theme.DEFAULT::id));
        page.addObject("accent", look.map(it -> it.accent().id()).orElseGet(Accent.DEFAULT::id));
        page.addObject("accents", theme.accents());
        page.addObject("style", LookStyle.DEFAULT.id());
        page.addObject("styles", theme.styles());
        page.addObject("currentPath", theme.currentPath(request));
        page.addObject("nativeApp", nativeApp.insideTheApp(request));
        page.addObject("nativeAppUrl", nativeApp.downloadUrl());
        page.addObject("supportEmail", support.supportEmail());
        page.addObject("privacyEmail", support.privacyEmail());
        currentUser.find().map(CurrentUser::displayName).ifPresent(name -> page.addObject("drawerName", name));
        return page;
    }
}
