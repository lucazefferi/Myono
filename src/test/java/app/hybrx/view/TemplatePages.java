package app.hybrx.view;

import java.util.Locale;
import java.util.Map;

import org.springframework.context.support.GenericApplicationContext;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.GenericWebApplicationContext;
import org.springframework.web.servlet.View;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.expression.ThymeleafEvaluationContext;
import org.thymeleaf.spring6.messageresolver.SpringMessageResolver;
import org.thymeleaf.spring6.view.ThymeleafViewResolver;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.IWebExchange;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

/**
 * Il motore delle prove che rendono: i template veri, i messaggi veri, in italiano.
 *
 * <p>Nasce il 26/09 con il taglio 4a (le schede), tirato fuori da {@link AgendaPages}, dove stava dal
 * taglio 3: le prove delle schede lo usano anche loro, e chiamare un metodo della classe dell'agenda
 * per rendere una scheda era un legame che non diceva niente (critica del server al piano, E10).
 *
 * <p>Due strade, perché sono due cose diverse da provare:
 * <ul>
 *   <li>{@link #main} rende il {@code <main>} di una pagina intera, che è quello che il layout
 *       prende: un'espressione sbagliata lì tronca la pagina con stato 200
 *       ({@link TheWholePageRendersTest});</li>
 *   <li>{@link #view} rende un <b>nome di vista</b> attraverso {@link ThymeleafViewResolver}, come
 *       fa il server per una risposta HTMX. Rendere il frammento a mano non prova che il controller
 *       lo possa restituire: il pezzo che si rompeva era il nome
 *       ({@code app.hybrx.controller.TheProposalReachesThePageTest}).</li>
 * </ul>
 */
public final class TemplatePages {

    private TemplatePages() {
    }

    /** Il {@code <main>} della pagina, con il modello che il controller scrive. */
    public static String main(String template, Map<String, Object> model) {
        GenericApplicationContext spring = new GenericApplicationContext();
        spring.refresh();

        MockServletContext servletContext = new MockServletContext();
        IWebExchange exchange = JakartaServletWebApplication
                .buildApplication(servletContext)
                .buildExchange(
                        new MockHttpServletRequest(servletContext), new MockHttpServletResponse());

        WebContext context = new WebContext(exchange, Locale.ITALIAN);
        context.setVariable(
                ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                new ThymeleafEvaluationContext(spring, null));
        withTheAdvice(model).forEach(context::setVariable);
        return ((TemplateEngine) engine()).process(template, java.util.Set.of("main"), context);
    }

    /** Il catalogo vero, letto una volta: quello che {@code ExercisePhotosAdvice} mette in ogni pagina. */
    private static final class Photos {
        static final Object CATALOG = new app.hybrx.controller.ExercisePhotosAdvice(
                new app.hybrx.service.ExerciseCatalog(app.hybrx.TestJson.mapper())).exercisePhotos();
    }

    /**
     * Il modello con quello che un advice mette in ogni pagina e che un frammento legge da solo: le miniature degli
     * esercizi (26/10). Come in produzione, dove la carta scambiata da una spunta lo riceve senza che il suo
     * controller lo scriva; una prova che vuole la pagina senza lo mette a null.
     */
    private static Map<String, Object> withTheAdvice(Map<String, Object> model) {
        Map<String, Object> all = new java.util.HashMap<>(model);
        if (!model.containsKey("exercisePhotos")) {
            all.put("exercisePhotos", Photos.CATALOG);
        }
        return all;
    }

    /**
     * Quello che il server manda per un nome di vista ({@code "fragments/plan-builder :: builder"}):
     * risolto e reso come lo rende {@code DispatcherServlet}.
     */
    public static String view(String viewName, Map<String, Object> model) {
        return view(viewName, model, Locale.ITALIAN);
    }

    /** Lo stesso, in una lingua data: l'inglese della pagina, dove i numeri hanno il punto. */
    public static String view(String viewName, Map<String, Object> model, Locale locale) {
        try {
            MockServletContext servletContext = new MockServletContext();
            GenericWebApplicationContext spring = new GenericWebApplicationContext(servletContext);
            spring.refresh();
            // ThymeleafView cerca il contesto Spring dove lo cerca DispatcherServlet: se non lo
            // trova, la resa non parte nemmeno.
            servletContext.setAttribute(
                    WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, spring);

            ThymeleafViewResolver resolver = new ThymeleafViewResolver();
            resolver.setTemplateEngine(engine());
            resolver.setApplicationContext(spring);
            resolver.setCharacterEncoding("UTF-8");

            View view = resolver.resolveViewName(viewName, locale);
            if (view == null) {
                throw new IllegalStateException("nessuna vista per " + viewName);
            }
            MockHttpServletRequest request = new MockHttpServletRequest(servletContext);
            MockHttpServletResponse response = new MockHttpServletResponse();
            view.render(withTheAdvice(model), request, response);
            return response.getContentAsString();
        } catch (Exception broken) {
            throw new IllegalStateException(viewName + " non si rende", broken);
        }
    }

    /** L'elemento intero che contiene il primo {@code marker}, dal suo tag d'apertura. */
    public static String element(String page, String marker) {
        int at = page.indexOf(marker);
        return at < 0 ? "" : whole(page, page.lastIndexOf('<', at));
    }

    /**
     * Un elemento intero dal suo tag d'apertura, contando le aperture e le chiusure dello stesso
     * nome: un {@code <div>} con dentro altri {@code <div>} finisce al suo {@code </div>}, non al
     * primo che si incontra.
     */
    public static String whole(String page, int start) {
        if (start < 0) {
            return "";
        }
        java.util.regex.Matcher name = java.util.regex.Pattern.compile("<([a-zA-Z0-9-]+)")
                .matcher(page);
        if (!name.find(start)) {
            return "";
        }
        String tag = name.group(1);
        java.util.regex.Matcher tags = java.util.regex.Pattern
                .compile("<(/?)" + tag + "(?=[\\s>/])").matcher(page);
        int depth = 0;
        int from = start;
        while (tags.find(from)) {
            depth += tags.group(1).isEmpty() ? 1 : -1;
            from = tags.end();
            if (depth == 0) {
                int close = page.indexOf('>', tags.end());
                return page.substring(start, close + 1);
            }
        }
        return page.substring(start);
    }

    private static SpringTemplateEngine engine() {
        ClassLoaderTemplateResolver templates = new ClassLoaderTemplateResolver();
        templates.setPrefix("templates/");
        templates.setSuffix(".html");
        templates.setTemplateMode(TemplateMode.HTML);
        templates.setCharacterEncoding("UTF-8");
        templates.setOrder(1);

        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);

        SpringMessageResolver copy = new SpringMessageResolver();
        copy.setMessageSource(messages);

        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addTemplateResolver(templates);
        engine.setMessageResolver(copy);
        return engine;
    }
}
