package app.hybrx.view;

import java.util.Locale;
import java.util.Map;

import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.GenericWebApplicationContext;
import org.springframework.web.servlet.View;
import org.thymeleaf.extras.springsecurity6.dialect.SpringSecurityDialect;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.messageresolver.SpringMessageResolver;
import org.thymeleaf.spring6.view.ThymeleafViewResolver;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

/**
 * Una pagina intera, con il layout vero - la barra, il cassetto, il selettore del colore - e l'accesso
 * fatto o no: quello che {@link TemplatePages#main} non rende, perché il layout chiede
 * {@code #authorization} (taglio 9, 27/09; il motore è quello di {@code TheDrawerRendersTest}).
 */
public final class LayoutPages {

    private LayoutPages() {
    }

    /** La vista risolta come la risolve il server, con l'atleta firmata o nessuno. */
    public static String render(String viewName, Map<String, ?> model, boolean signedIn) {
        return render(viewName, model, signedIn, Map.of());
    }

    /** Lo stesso, con i parametri dell'indirizzo ({@code ${param.deleted}} li legge dalla richiesta). */
    public static String render(String viewName, Map<String, ?> model, boolean signedIn, Map<String, String> params) {
        MockServletContext servletContext = new MockServletContext();
        GenericWebApplicationContext spring = new GenericWebApplicationContext(servletContext);
        spring.registerBean("webSecurityExpressionHandler",
                org.springframework.security.web.access.expression.DefaultWebSecurityExpressionHandler.class);
        // I messaggi anche per il contesto di Spring, come nell'applicazione: th:errors risolve i codici
        // di un errore di campo da lì, non dal risolutore di Thymeleaf.
        spring.registerBean("messageSource", ResourceBundleMessageSource.class, () -> {
            ResourceBundleMessageSource source = new ResourceBundleMessageSource();
            source.setBasename("messages");
            source.setDefaultEncoding("UTF-8");
            source.setFallbackToSystemLocale(false);
            return source;
        });
        spring.refresh();
        servletContext.setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, spring);

        ClassLoaderTemplateResolver templates = new ClassLoaderTemplateResolver();
        templates.setPrefix("templates/");
        templates.setSuffix(".html");
        templates.setTemplateMode(TemplateMode.HTML);
        templates.setCharacterEncoding("UTF-8");

        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        SpringMessageResolver resolver = new SpringMessageResolver();
        resolver.setMessageSource(messages);

        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addTemplateResolver(templates);
        engine.setMessageResolver(resolver);
        engine.addDialect(new SpringSecurityDialect());

        ThymeleafViewResolver views = new ThymeleafViewResolver();
        views.setTemplateEngine(engine);
        views.setApplicationContext(spring);
        views.setCharacterEncoding("UTF-8");

        // Anonima come nell'applicazione vera: il filtro dell'anonimo mette sempre un'autenticazione.
        SecurityContextHolder.getContext().setAuthentication(signedIn
                ? new UsernamePasswordAuthenticationToken("giulia@example.com", "n/a",
                        AuthorityUtils.createAuthorityList("ROLE_USER"))
                : new org.springframework.security.authentication.AnonymousAuthenticationToken("anonimo",
                        "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));
        try {
            View view = views.resolveViewName(viewName, Locale.ITALIAN);
            MockHttpServletRequest request = new MockHttpServletRequest(servletContext);
            request.addPreferredLocale(Locale.ITALIAN);
            params.forEach(request::setParameter);
            MockHttpServletResponse response = new MockHttpServletResponse();
            view.render(model, request, response);
            return response.getContentAsString();
        } catch (Exception broken) {
            throw new IllegalStateException(viewName + " non si rende", broken);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    /** Il {@code <main>} della pagina resa. */
    public static String main(String page) {
        return TemplatePages.element(page, "<main");
    }
}
