package app.koraei.common.web;

import app.koraei.auth.web.LanguageAwareAuthenticationSuccessHandler;
import app.koraei.common.SupportedLanguage;

import java.time.Duration;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.i18n.CookieLocaleResolver;
import org.springframework.web.servlet.i18n.LocaleChangeInterceptor;


/**
 * Language selection for the UI (English and Italian).
 *
 * <p>How a request's language is decided, in order:
 *
 * <ol>
 *   <li>an explicit {@code ?lang=} parameter — this is how the switcher on the login page works,
 *       before anyone is authenticated;
 *   <li>otherwise the {@code LANG} cookie, which is also what login writes from the athlete's saved
 *       preference (see {@code LanguageAwareAuthenticationSuccessHandler});
 *   <li>otherwise the browser's {@code Accept-Language};
 *   <li>otherwise English.
 * </ol>
 *
 * <p>Only the languages in {@link SupportedLanguage} are accepted. Both the resolver and the
 * interceptor are restricted to that list, so a hand-crafted {@code ?lang=} value cannot push an
 * arbitrary string into the cookie.
 */
@Configuration
public class LocaleConfig implements WebMvcConfigurer {

    /** Cookie name; short and unremarkable, holds a language tag and nothing else. */
    public static final String LOCALE_COOKIE = "LANG";

    @Bean
    LocaleResolver localeResolver() {
        SupportedLanguageLocaleResolver resolver = new SupportedLanguageLocaleResolver(LOCALE_COOKIE);
        resolver.setCookieHttpOnly(false); // holds no secret; script-readable is harmless here
        resolver.setCookieMaxAge(Duration.ofDays(365));
        resolver.setCookiePath("/");
        return resolver;
    }

    @Bean
    LocaleChangeInterceptor localeChangeInterceptor() {
        LocaleChangeInterceptor interceptor = new LocaleChangeInterceptor();
        interceptor.setParamName("lang");
        // An unknown tag is ignored instead of raising an error: a bad link should not produce a
        // stack trace for the visitor.
        interceptor.setIgnoreInvalidLocale(true);
        return interceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(localeChangeInterceptor());
    }
}
