package app.koraei.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import app.koraei.model.SupportedLanguage;
import app.koraei.security.CurrentUserProvider;
import app.koraei.service.UserService;

/**
 * Writes the athlete's language choice down when they make it.
 *
 * <p>{@code ?lang=} changes a cookie and, until now, nothing else. The interface followed
 * immediately, which is why nobody noticed that {@code users.preferred_language} still said
 * whatever it said at registration — {@code 'en'}, for everybody.
 *
 * <p>That gap has been visible twice. The coach answered in English to athletes reading Italian
 * pages, fixed by letting the request's locale win. And the nightly observation still did, because
 * a job that runs at three in the morning has no request to take a locale from and correctly falls
 * back to the column: "The athlete's acute-to-chronic ratio is 0.88" under an Italian dashboard.
 *
 * <p>The fix is not another fallback. It is to stop the two disagreeing: a switch is a preference,
 * so it is stored, and everything that reads the column — the nightly jobs, the login handler that
 * restores the language on the next device — agrees with what the athlete actually chose.
 *
 * <p>Only when it differs, so an ordinary page view writes nothing. Only for a signed-in athlete;
 * the language switcher on the login page has no account to store against, and the cookie is the
 * whole mechanism there.
 */
@Component
public class PersistLanguageInterceptor implements HandlerInterceptor {

    /** The parameter that changes the language, as configured on the change interceptor. */
    private static final String LANG_PARAM = "lang";

    private final UserService users;
    private final CurrentUserProvider currentUser;

    public PersistLanguageInterceptor(UserService users, CurrentUserProvider currentUser) {
        this.users = users;
        this.currentUser = currentUser;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response,
            Object handler) {
        if (request.getParameter(LANG_PARAM) == null) {
            return true;
        }
        // After LocaleChangeInterceptor, so this is the clamped, supported language it settled on
        // rather than whatever was in the query string.
        SupportedLanguage chosen = SupportedLanguage.fromTagOrDefault(
                LocaleContextHolder.getLocale().toLanguageTag());
        var athlete = currentUser.find().orElse(null);
        if (athlete == null) {
            return true;
        }
        if (users.getPreferredLanguage(athlete.id()) != chosen) {
            users.updatePreferredLanguage(athlete.id(), chosen);
        }
        return true;
    }
}
