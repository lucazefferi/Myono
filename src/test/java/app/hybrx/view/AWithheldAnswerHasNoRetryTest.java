package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;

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

import app.hybrx.model.DashboardBox;
import app.hybrx.service.CoachTopicPolicy;

/**
 * Dopo una risposta trattenuta il riquadro dice perché, e non offre di riprovare.
 *
 * <p>Il bottone «Riprova» è la via d'uscita da un errore passeggero del fornitore. Una risposta
 * trattenuta non lo è: è stata pagata, il suo segno è scritto con i fatti di cui parlava (scan
 * S-105), e riprovare con gli stessi fatti darebbe la stessa risposta - un bottone che non fa
 * niente. Il frammento si rende davvero: la condizione è sul bottone, e una condizione scritta si
 * prova solo guardando cosa esce.
 */
class AWithheldAnswerHasNoRetryTest {

    private static final String CALL =
            "<th:block th:replace=\"~{fragments/box-comment :: comment}\"></th:block>";

    private static String render(String errorKey) {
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
        IWebExchange exchange = JakartaServletWebApplication.buildApplication(servletContext)
                .buildExchange(new MockHttpServletRequest(servletContext),
                        new MockHttpServletResponse());
        WebContext context = new WebContext(exchange, Locale.ITALIAN);
        context.setVariable(
                ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                new ThymeleafEvaluationContext(spring, null));
        context.setVariable("box", DashboardBox.LOAD);
        context.setVariable("boxAdvice", null);
        context.setVariable("boxCommentError", errorKey);
        context.setVariable("boxCommentPending", false);
        return engine.process(CALL, context);
    }

    @Test
    @DisplayName("dopo un errore del fornitore c'è il bottone per riprovare")
    void aProviderErrorCanBeRetried() {
        assertThat(render("dashboard.comment.error.providerDown"))
                .contains("action=\"/dashboard/comment/load\"");
    }

    @Test
    @DisplayName("dopo una risposta trattenuta c'è l'avviso e basta")
    void aWithheldAnswerIsNotRetried() {
        String markup = render(CoachTopicPolicy.WITHHELD_KEY);

        assertThat(markup).contains(CoachTopicPolicy.WITHHELD_KEY);
        assertThat(markup).doesNotContain("action=\"/dashboard/comment/load\"");
    }
}
