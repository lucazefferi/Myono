package app.aicoach.common.web;

import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.i18n.LocaleContext;
import org.springframework.context.i18n.SimpleLocaleContext;
import org.springframework.lang.Nullable;
import org.springframework.web.servlet.i18n.CookieLocaleResolver;

import app.aicoach.common.SupportedLanguage;

/**
 * Cookie-backed locale resolver that only ever yields a language the application actually ships.
 *
 * <p>The locale comes from user-controlled input — a {@code ?lang=} parameter or a cookie the
 * client can edit — so both directions are clamped to {@link SupportedLanguage}: reading an
 * unexpected value falls back to the default, and writing one is impossible. Without this, a
 * crafted value would be stored in the cookie and echoed back on every later request.
 */
public class SupportedLanguageLocaleResolver extends CookieLocaleResolver {

    public SupportedLanguageLocaleResolver(String cookieName) {
        super(cookieName);
        setDefaultLocale(SupportedLanguage.DEFAULT.toLocale());
    }

    @Override
    public Locale resolveLocale(HttpServletRequest request) {
        return clamp(super.resolveLocale(request));
    }

    @Override
    public void setLocaleContext(
            HttpServletRequest request, @Nullable HttpServletResponse response, @Nullable LocaleContext localeContext) {
        Locale requested = localeContext != null ? localeContext.getLocale() : null;
        super.setLocaleContext(request, response, new SimpleLocaleContext(clamp(requested)));
    }

    /** Maps any locale onto a supported one, falling back to the default. */
    private Locale clamp(@Nullable Locale locale) {
        String tag = locale != null ? locale.toLanguageTag() : null;
        return SupportedLanguage.fromTagOrDefault(tag).toLocale();
    }
}
