package app.myono.security;



import app.myono.model.SupportedLanguage;
import app.myono.service.AppOpens;
import app.myono.service.OnboardingService;
import app.myono.service.UserService;

import java.io.IOException;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;
import org.springframework.security.web.savedrequest.NullRequestCache;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.LocaleResolver;


/**
 * Runs on successful login: applies the athlete's saved UI language, then sends the athlete to the
 * dashboard.
 *
 * <p>This is what makes the language preference stick across devices — the choice lives on the
 * account, and login is the moment we know whose preference to apply. Before login, the language
 * comes from the switcher on the login page (a cookie).
 *
 * <p><b>Always the dashboard, never the page they were on.</b> Reported from production: <i>"quando
 * accedo all'app mostra sempre un messaggio di errore nel caricamento della pagina e appare 'torna
 * alla Dashboard'"</i>, and it is this handler's doing. Spring saves the request that triggered the
 * sign-in and returns to it afterwards, which reads well and works badly here: the request that
 * triggers it is rarely a page. This deployment restarts on every release, so sessions die under an
 * open application, and the next thing the browser sends is whatever it was going to send anyway — an
 * HTMX fragment request, or a form post. Both get saved. A fragment url returns a bare card with no
 * page around it; a POST url fetched as a GET is a 405, which renders as the error page with "Torna
 * alla dashboard" on it. Either way the athlete signs in correctly and lands on something broken.
 *
 * <p>Deep links are the cost, and it is small: they only ever worked for somebody who followed a link
 * to a page while signed out, which on a phone application people reach through the icon is close to
 * nobody. Asked for in those words — <i>"voglio che d'ora in poi ogni accesso venga forzato alla
 * Dashboard"</i> — and it removes the whole class of "where did it put me" faults rather than the one
 * that was reported. Since round 4 of the scan the request is not even saved: the chain keeps no
 * request cache, because saving it cost a session per anonymous refusal and nothing followed it.
 *
 * <p>It is also where the guided setup begins. An athlete who has never been through it is sent to
 * {@code /welcome} rather than to a dashboard with nothing in it - which was the first thing every new
 * account used to see.
 *
 * <p>And it writes the hour of the last access ({@link AppOpens#signedIn}, V247), for the admins' «Utenti» page: the
 * page after is an opening only after half an hour of silence, and a sign-in is an access all the same. With the hour goes
 * the device the sign-in came from (V255: the iPhone app, the Android app or the site, read from the request as
 * {@code AppOpenInterceptor#deviceOf} reads every page), which the page writes under it.
 */
@Component
public class LanguageAwareAuthenticationSuccessHandler extends SavedRequestAwareAuthenticationSuccessHandler {

    private static final Logger securityLog = LoggerFactory.getLogger("SECURITY");

    private final UserService userService;
    private final LocaleResolver localeResolver;
    private final OnboardingService onboarding;
    private final AppOpens opens;

    public LanguageAwareAuthenticationSuccessHandler(
            UserService userService, LocaleResolver localeResolver, OnboardingService onboarding, AppOpens opens) {
        this.userService = userService;
        this.localeResolver = localeResolver;
        this.onboarding = onboarding;
        this.opens = opens;
        setDefaultTargetUrl("/dashboard");
        // Nothing is saved to clear: the chain keeps no request cache (SecurityConfig), because
        // nothing followed a saved request and saving it cost a session per anonymous refusal
        // (scan, giro 4).
        setRequestCache(new NullRequestCache());
        // The one line that answers "ogni accesso venga forzato alla Dashboard": the parent goes to
        // the default target whatever the request was.
        setAlwaysUseDefaultTargetUrl(true);
    }

    @Override
    public void onAuthenticationSuccess(
            HttpServletRequest request, HttpServletResponse response, Authentication authentication)
            throws IOException, ServletException {

        if (authentication.getPrincipal() instanceof CurrentUserPrincipal principal) {
            securityLog.info("Successful login userId={}", principal.userId());
            opens.signedIn(principal.userId(), app.myono.config.AppOpenInterceptor.deviceOf(request));
            applyPreferredLanguage(request, response, principal);

            if (onboarding.isOpen(principal.userId())) {
                // The setup comes before the dashboard, and there is nothing left to weigh it
                // against: a saved request used to be a reason to skip it, and none is kept.
                getRedirectStrategy().sendRedirect(request, response, "/welcome");
                return;
            }
        }

        super.onAuthenticationSuccess(request, response, authentication);
    }

    private void applyPreferredLanguage(
            HttpServletRequest request, HttpServletResponse response, CurrentUserPrincipal principal) {
        SupportedLanguage language = userService.getPreferredLanguage(principal.userId());
        localeResolver.setLocale(request, response, language.toLocale());
    }
}
