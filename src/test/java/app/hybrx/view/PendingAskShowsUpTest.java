package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.expression.ThymeleafEvaluationContext;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.templateresolver.StringTemplateResolver;
import org.thymeleaf.web.IWebExchange;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

/**
 * La chat si apre con il messaggio gia' a schermo e l'animazione che dice che il coach scrive.
 *
 * <p><i>"Quando mando un messaggio di risposta deve aprire subito la chat col mio mess e animazione
 * 'sta scrivendo'."</i> Prima l'atleta restava sulla home con la barra congelata per dieci o quindici
 * secondi, perche' {@code /chat/ask} chiamava il modello e reindirizzava dopo.
 *
 * <p>Il frammento si rende davvero, invece di cercare una riga nel sorgente: il blocco sta dentro a
 * {@code #thread} apposta - la risposta sostituisce il thread per intero e se lo porta via - e una
 * condizione messa sullo stesso tag di un'inclusione e' l'errore ricorrente di questo progetto.
 */
class PendingAskShowsUpTest {

    private static final String CALL =
            "<th:block th:replace=\"~{fragments/chat-messages :: thread}\"></th:block>";

    /** Il frammento reso con addosso solo quello che gli serve per stare in piedi. */
    private static String render(String pendingAsk) {
        ClassLoaderTemplateResolver templates = new ClassLoaderTemplateResolver();
        templates.setPrefix("templates/");
        templates.setSuffix(".html");
        templates.setTemplateMode(TemplateMode.HTML);
        templates.setCharacterEncoding("UTF-8");
        templates.setCheckExistence(true);
        templates.setOrder(1);

        StringTemplateResolver host = new StringTemplateResolver();
        host.setTemplateMode(TemplateMode.HTML);
        host.setOrder(2);

        GenericApplicationContext spring = new GenericApplicationContext();
        spring.refresh();

        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addTemplateResolver(templates);
        engine.addTemplateResolver(host);

        MockServletContext servletContext = new MockServletContext();
        IWebExchange exchange = JakartaServletWebApplication
                .buildApplication(servletContext)
                .buildExchange(
                        new MockHttpServletRequest(servletContext), new MockHttpServletResponse());

        WebContext context = new WebContext(exchange, Locale.ITALIAN);
        context.setVariable(
                ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                new ThymeleafEvaluationContext(spring, null));
        // Una conversazione vuota: il ciclo dei giorni non gira, e quello che si guarda e' solo
        // cio' che la home ha appena mandato.
        context.setVariable("messages", List.of());
        context.setVariable("chatDays", List.of());
        context.setVariable("conversationId", UUID.randomUUID());
        context.setVariable("pendingAsk", pendingAsk);
        context.setVariable("pendingBox", "LOAD");
        return engine.process(CALL, context);
    }

    @Test
    @DisplayName("il messaggio appena mandato e' gia' a schermo, e la chiamata parte da sola")
    void theMessageIsThereAndTheCallFiresItself() {
        String markup = render("Le mie schede non sono per la parte inferiore");

        assertThat(markup)
                .as("le proprie parole, subito, invece di una barra congelata sulla home")
                .contains("Le mie schede non sono per la parte inferiore");
        assertThat(markup)
                .as("nessuno deve premere niente perche' la domanda parta")
                .contains("hx-trigger=\"load\"");
        assertThat(markup)
                .as("la scheda che ha fatto la domanda viaggia con il messaggio")
                .contains("name=\"box\"");
    }

    @Test
    @DisplayName("senza niente in sospeso il thread e' quello di sempre")
    void nothingPendingDrawsNothing() {
        String markup = render(null);

        assertThat(markup).doesNotContain("chat-pending");
        assertThat(markup)
                .as("nessuna chiamata parte da sola su una chat aperta normalmente")
                .doesNotContain("hx-trigger=\"load\"");
    }
}
