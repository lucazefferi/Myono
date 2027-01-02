package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring6.expression.ThymeleafEvaluationContext;
import org.thymeleaf.spring6.messageresolver.SpringMessageResolver;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.IWebExchange;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

/**
 * Da ogni schermata si torna indietro, e si torna indietro nello stesso modo.
 *
 * <p>Chiesto così: <i>«le varie pagine devono avere torna indietro come (stile torna alle schede),
 * il messaggio può essere anche generico Indietro»</i>. Il modello era la procedura guidata della
 * scheda nuova, che era l'unica schermata dell'applicazione ad averlo: da tutte le altre si usciva
 * solo aprendo il cassetto o la barra in basso, cioè scegliendo una destinazione invece di
 * tornare da dove si era arrivati.
 *
 * <p><b>Le uniche schermate senza sono le tre della barra in basso</b> — home, agenda e chat — più
 * l'ingresso, le pagine di errore (che hanno già la loro via d'uscita) e i passi
 * dell'iscrizione, che hanno un indietro loro: quello torna al <i>passo</i> precedente, non al
 * padre, ed è una cosa diversa che si chiama uguale. Tutto il resto lo porta, e questa prova è il
 * pavimento: una schermata nuova che se ne dimentica diventa rossa qui invece che due mesi dopo. Una pagina nella cornice di
 * chi chiede una cosa alla volta (28/12, {@code fragments/onboarding-shell}) ha il suo in cima alla cornice.
 *
 * <p>Il secondo controllo è l'unico che conta davvero, ed è di rendering: <b>il frammento prende un
 * parametro</b>, e un'espressione di collegamento passata come argomento è la cosa che o funziona o
 * tronca la pagina con stato 200. Leggerla nel sorgente non lo dice; renderla sì.
 */
class EveryPageHasAWayBackTest {

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");

    /**
     * Le schermate che deliberatamente non hanno un "indietro", e la ragione per ognuna.
     *
     * <p>È un elenco scritto a mano, e va bene che lo sia: ogni riga è una decisione. Una pagina
     * nuova non finisce qui dentro per errore — ci finisce perché qualcuno ha scritto perché.
     */
    private static final Set<String> WITHOUT_ONE = Set.of(
            "dashboard/index",   // destinazione della barra in basso: è lei il posto dove si torna
            "training/planned",  // destinazione della barra in basso
            "chat/index",        // destinazione della barra in basso
            "auth/login",        // fuori dal guscio, non c'è nessun dentro da cui tornare
            "auth/register",
            "auth/entrance",     // the first screen of the app (02/01): nothing before it to go back to
            "error/403",         // hanno già la loro via d'uscita, con le parole del caso
            "error/404",
            "error/413",
            "error/500",
            "error/503",
            "training/start",       // «Scegli la scheda», a schermo intero come il mock (23/10): la X in alto torna alla home
            "training/live-run",    // a schermo intero: la X da pronta, poi si esce con STOP e il riepilogo
            "user/tester-welcome",  // il messaggio del test (04/11): a schermo intero, si esce con la spunta, o con «Torna a Myono»
            "training/live-intervals", // a schermo intero, come la corsa (lotto 2): la X da pronte, poi STOP e il riepilogo
            "recap/year",          // «Il tuo 2026», a schermo intero (27/12): la X in alto torna alla home, e «Chiudi» in fondo all'ultima storia
            "layout");           // non è una pagina, è il guscio di tutte

    @Test
    @DisplayName("ogni schermata che non è una destinazione della barra porta il collegamento indietro")
    void everyPageCarriesIt() throws IOException {
        List<String> without = new ArrayList<>();
        for (Path file : pages()) {
            String name = TEMPLATES.relativize(file).toString().replace(".html", "");
            if (WITHOUT_ONE.contains(name) || name.startsWith("onboarding/")) {
                continue;
            }
            String page = stripComments(Files.readString(file));
            if (!page.contains("fragments/back-link :: back(") && !page.contains("fragments/back-link :: backExact(")
                    && !page.contains("fragments/back-link :: backArrow(") && !page.contains("fragments/onboarding-shell :: shell(")) {
                without.add(name);
            }
        }

        assertThat(without)
                .as("una schermata senza via di ritorno lascia il cassetto come unica uscita, cioè"
                        + " obbliga a scegliere una destinazione invece di tornare indietro. Se è"
                        + " voluto, la riga va in WITHOUT_ONE con scritto perché.")
                .isEmpty();
    }

    @Test
    @DisplayName("e il frammento si rende davvero, con la destinazione che gli passa la pagina")
    void theFragmentRenders() {
        String html = render("~{fragments/back-link :: back(@{/plans})}");

        assertThat(html)
                .as("un'espressione di collegamento come argomento di un frammento o funziona o"
                        + " tronca la pagina con stato 200, e solo il rendering lo dice")
                .contains("class=\"back-link\"")
                .contains("href=\"/plans\"")
                .contains("Indietro");
    }

    /** E il segno della chevron sta nel foglio di stile, non nel markup ripetuto a mano. */
    @Test
    @DisplayName("la chevron la disegna il foglio di stile")
    void theChevronIsDrawnByTheStylesheet() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"));
        Matcher rule = Pattern.compile("\\.back-link::before \\{([^}]*)}").matcher(css);

        assertThat(rule.find()).as("la regola esiste").isTrue();
        assertThat(rule.group(1)).contains("content: \"‹\"");
    }

    private static List<Path> pages() throws IOException {
        try (Stream<Path> files = Files.walk(TEMPLATES)) {
            return files.filter(file -> file.toString().endsWith(".html"))
                    .filter(EveryPageHasAWayBackTest::isAPage)
                    .sorted()
                    .toList();
        }
    }

    /** Una pagina è ciò che consegna il proprio {@code <main>} al guscio; il resto sono pezzi. */
    private static boolean isAPage(Path file) {
        try {
            return Files.readString(file).contains("layout :: page(");
        } catch (IOException problem) {
            throw new IllegalStateException(file.toString(), problem);
        }
    }

    /** Un commento che spiega perché una schermata non ha l'indietro non è un indietro. */
    private static String stripComments(String html) {
        return html.replaceAll("(?s)<!--.*?-->", "");
    }

    private static String render(String fragmentExpression) {
        ClassLoaderTemplateResolver templates = new ClassLoaderTemplateResolver();
        templates.setPrefix("templates/");
        templates.setSuffix(".html");
        templates.setTemplateMode(TemplateMode.HTML);
        templates.setCharacterEncoding("UTF-8");
        templates.setOrder(2);

        // Il risolutore per stringhe va PRIMA, e solo su cio' che comincia per "<main": altrimenti
        // si prende anche "fragments/back-link" e rende il nome del file invece del file.
        org.thymeleaf.templateresolver.StringTemplateResolver inline =
                new org.thymeleaf.templateresolver.StringTemplateResolver();
        inline.setTemplateMode(TemplateMode.HTML);
        inline.setResolvablePatterns(Set.of("<main*"));
        inline.setOrder(1);

        GenericApplicationContext spring = new GenericApplicationContext();
        spring.refresh();

        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");

        SpringMessageResolver resolver = new SpringMessageResolver();
        resolver.setMessageSource(messages);

        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addTemplateResolver(templates);
        engine.addTemplateResolver(inline);
        engine.setMessageResolver(resolver);

        MockServletContext servletContext = new MockServletContext();
        IWebExchange exchange = JakartaServletWebApplication
                .buildApplication(servletContext)
                .buildExchange(
                        new MockHttpServletRequest(servletContext), new MockHttpServletResponse());

        WebContext context = new WebContext(exchange, Locale.ITALIAN);
        context.setVariable(
                ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                new ThymeleafEvaluationContext(spring, null));

        // La pagina lo scrive esattamente così, dentro al proprio <main>.
        String page = "<main xmlns:th=\"http://www.thymeleaf.org\">"
                + "<div th:replace=\"" + fragmentExpression + "\">Back.</div></main>";
        return ((TemplateEngine) engine).process(page, context);
    }
}
