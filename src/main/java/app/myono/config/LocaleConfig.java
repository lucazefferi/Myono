package app.myono.config;



import app.myono.model.SupportedLanguage;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import app.myono.controller.OnboardingGate;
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
 *   <li>otherwise Italian, which is {@link SupportedLanguage#DEFAULT}.
 * </ol>
 *
 * <p>The browser's {@code Accept-Language} is deliberately not in that list. Setting a default locale
 * on the resolver is what takes it out: a phone set to English, belonging to somebody who trains in
 * Italian, would otherwise open the sign-in page in the wrong language - and the sign-in page is
 * exactly where a new athlete does not yet know there is a switch.
 *
 * <p>Only the languages in {@link SupportedLanguage} are accepted. Both the resolver and the
 * interceptor are restricted to that list, so a hand-crafted {@code ?lang=} value cannot push an
 * arbitrary string into the cookie.
 */
@Configuration
public class LocaleConfig implements WebMvcConfigurer {

    /** Cookie name; short and unremarkable, holds a language tag and nothing else. */
    public static final String LOCALE_COOKIE = "LANG";

    /**
     * The cookie's own attributes, and why all three are on.
     *
     * <p>Reported by a scanner against production: {@code LANG} went out with neither HttpOnly nor
     * Secure. Both were true, and the first was deliberate — the comment here said the cookie "holds
     * no secret, script-readable is harmless". That reasoning was wrong in a way worth writing down:
     * the question is not whether the value is a secret, it is whether anything of ours needs to
     * read it from a script. Nothing does — the language is decided server-side on every request —
     * so the flag costs nothing and removes the cookie from the reach of any script that ever ends
     * up on a page. A permission granted for no reason is still a permission.
     *
     * <p>Secure follows the same switch as the session and the look cookie, so it is on everywhere
     * except local development over plain http, where a Secure cookie would simply never be sent
     * back and the language would reset on every click.
     *
     * <p>SameSite=Lax, like the look cookie. It is not a defence against anything here — the cookie
     * carries two letters — but the browser's default when the attribute is missing differs between
     * browsers and versions, and a stated value is one fewer thing that behaves differently for one
     * athlete than for another.
     */
    @Bean
    LocaleResolver localeResolver(
            @Value("${app.security.cookie-secure:true}") boolean secureCookies) {
        SupportedLanguageLocaleResolver resolver = new SupportedLanguageLocaleResolver(LOCALE_COOKIE);
        resolver.setCookieHttpOnly(true);
        resolver.setCookieSecure(secureCookies);
        resolver.setCookieSameSite("Lax");
        resolver.setCookieMaxAge(Duration.ofDays(365));
        resolver.setCookiePath("/");
        return resolver;
    }

    private final PersistLanguageInterceptor persistLanguage;
    private final OnboardingGate onboardingGate;
    private final TouchInterceptor touches;
    private final app.myono.security.AdminGate adminGate;
    private final AppOpenInterceptor opens;
    private final PageFilesInterceptor pageFiles;

    public LocaleConfig(PersistLanguageInterceptor persistLanguage, OnboardingGate onboardingGate,
            TouchInterceptor touches, app.myono.security.AdminGate adminGate, AppOpenInterceptor opens,
            PageFilesInterceptor pageFiles) {
        this.persistLanguage = persistLanguage;
        this.onboardingGate = onboardingGate;
        this.touches = touches;
        this.adminGate = adminGate;
        this.opens = opens;
        this.pageFiles = pageFiles;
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

    /**
     * Ogni numero decimale che arriva da un modulo passa da {@link app.myono.dto.Decimals} (S-022).
     *
     * <p>Il convertitore di Spring legge {@code "1e-64000000"} senza errori, e il costo arriva al primo
     * conto. Registrato qui vale per tutti i moduli e i parametri, anche quelli di domani: chiuso per
     * difetto, invece che un controllo in ogni servizio che qualcuno deve ricordarsi di aggiungere.
     */
    @Override
    public void addFormatters(org.springframework.format.FormatterRegistry registry) {
        registry.addConverter(String.class, java.math.BigDecimal.class,
                typed -> typed == null || typed.isBlank() ? null : app.myono.dto.Decimals.parse(typed));
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(localeChangeInterceptor());
        // After the one above, deliberately: it reads the language that interceptor settled on,
        // already clamped to a supported one, rather than the raw query string.
        registry.addInterceptor(persistLanguage);
        // And last: the gate that holds a brand-new account inside the guided setup. After the two
        // language interceptors so that the setup screen it sends them to is drawn in the language
        // they just picked - a gate that fired first would redirect before ?lang= had been read, and
        // the athlete would answer the first question in the wrong language.
        registry.addInterceptor(onboardingGate);
        // Le pagine degli admin, dopo il cancello dell'onboarding: per chi non è admin rispondono come un indirizzo che non
        // c'è, e un indirizzo che non c'è passa anche lui dal cancello dell'onboarding (22/11, AdminGate).
        registry.addInterceptor(adminGate).addPathPatterns(app.myono.security.AdminGate.PATHS);
        // Le aperture dell'app, per la pagina «Utenti» (V246): mai i file, /api, le pagine degli admin (AppOpenInterceptor).
        registry.addInterceptor(opens).excludePathPatterns(AppOpenInterceptor.NOT_AN_OPENING);
        // I gesti che salvano qualcosa: i consigli della home aspettano che l'atleta abbia smesso (04/11).
        registry.addInterceptor(touches);
        // Which app.css and app.js go with a piece of a page (29/12).
        registry.addInterceptor(pageFiles);
    }
}
