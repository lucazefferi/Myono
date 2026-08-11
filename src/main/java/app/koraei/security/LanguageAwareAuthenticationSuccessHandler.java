package app.koraei.security;



import app.koraei.model.SupportedLanguage;
import app.koraei.service.OnboardingService;
import app.koraei.service.UserService;

import java.io.IOException;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;
import org.springframework.security.web.savedrequest.RequestCache;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.LocaleResolver;


/**
 * Runs on successful login: applies the athlete's saved UI language, then continues to the page
 * they were originally heading for.
 *
 * <p>This is what makes the language preference stick across devices — the choice lives on the
 * account, and login is the moment we know whose preference to apply. Before login, the language
 * comes from the switcher on the login page (a cookie).
 *
 * <p>Extends {@link SavedRequestAwareAuthenticationSuccessHandler} so that deep links keep working:
 * a visitor sent to the login page while requesting {@code /profile} lands on {@code /profile}
 * afterwards, not on the dashboard.
 *
 * <p>It is also where the guided setup begins. An athlete who has never been through it, and who was
 * not on their way to a particular page, is sent to {@code /welcome} rather than to a dashboard with
 * nothing in it - which was the first thing every new account used to see.
 */
@Component
public class LanguageAwareAuthenticationSuccessHandler extends SavedRequestAwareAuthenticationSuccessHandler {

    private static final Logger securityLog = LoggerFactory.getLogger("SECURITY");

    private final UserService userService;
    private final LocaleResolver localeResolver;
    private final OnboardingService onboarding;

    /**
     * Read here to decide where to send the athlete, and handed to the parent so both look at the same
     * one. Two caches would be two answers to "was there a page they were trying to reach".
     */
    private final RequestCache requestCache = new HttpSessionRequestCache();

    public LanguageAwareAuthenticationSuccessHandler(
            UserService userService, LocaleResolver localeResolver, OnboardingService onboarding) {
        this.userService = userService;
        this.localeResolver = localeResolver;
        this.onboarding = onboarding;
        setDefaultTargetUrl("/dashboard");
        setRequestCache(requestCache);
    }

    @Override
    public void onAuthenticationSuccess(
            HttpServletRequest request, HttpServletResponse response, Authentication authentication)
            throws IOException, ServletException {

        if (authentication.getPrincipal() instanceof CurrentUserPrincipal principal) {
            securityLog.info("Successful login userId={}", principal.userId());
            applyPreferredLanguage(request, response, principal);

            if (shouldWelcome(request, response, principal)) {
                getRedirectStrategy().sendRedirect(request, response, "/welcome");
                return;
            }
        }

        super.onAuthenticationSuccess(request, response, authentication);
    }

    /**
     * Whether this login should open the guided setup instead of the dashboard.
     *
     * <p>Two conditions, and the second is the one that is easy to forget: the setup must still be open
     * for this athlete, <em>and</em> there must be no saved request. Somebody who followed a link to
     * /planned and was asked to sign in is trying to reach /planned; dropping them into a welcome
     * wizard would be the application deciding it knows better, on the one journey where it plainly
     * does not.
     *
     * <p>The default target is left alone. This handler is a singleton, so changing its default per
     * login would be a race between two people signing in at the same moment.
     */
    private boolean shouldWelcome(
            HttpServletRequest request, HttpServletResponse response, CurrentUserPrincipal principal) {
        return requestCache.getRequest(request, response) == null
                && onboarding.isOpen(principal.userId());
    }

    private void applyPreferredLanguage(
            HttpServletRequest request, HttpServletResponse response, CurrentUserPrincipal principal) {
        SupportedLanguage language = userService.getPreferredLanguage(principal.userId());
        localeResolver.setLocale(request, response, language.toLocale());
    }
}
