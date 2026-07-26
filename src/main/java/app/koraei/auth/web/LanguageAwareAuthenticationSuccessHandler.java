package app.koraei.auth.web;

import app.koraei.common.CurrentUserPrincipal;
import app.koraei.common.SupportedLanguage;
import app.koraei.user.service.UserService;

import java.io.IOException;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;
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
 */
@Component
public class LanguageAwareAuthenticationSuccessHandler extends SavedRequestAwareAuthenticationSuccessHandler {

    private static final Logger securityLog = LoggerFactory.getLogger("SECURITY");

    private final UserService userService;
    private final LocaleResolver localeResolver;

    public LanguageAwareAuthenticationSuccessHandler(UserService userService, LocaleResolver localeResolver) {
        this.userService = userService;
        this.localeResolver = localeResolver;
        setDefaultTargetUrl("/dashboard");
    }

    @Override
    public void onAuthenticationSuccess(
            HttpServletRequest request, HttpServletResponse response, Authentication authentication)
            throws IOException, ServletException {

        if (authentication.getPrincipal() instanceof CurrentUserPrincipal principal) {
            securityLog.info("Successful login userId={}", principal.userId());
            applyPreferredLanguage(request, response, principal);
        }

        super.onAuthenticationSuccess(request, response, authentication);
    }

    private void applyPreferredLanguage(
            HttpServletRequest request, HttpServletResponse response, CurrentUserPrincipal principal) {
        SupportedLanguage language = userService.getPreferredLanguage(principal.userId());
        localeResolver.setLocale(request, response, language.toLocale());
    }
}
