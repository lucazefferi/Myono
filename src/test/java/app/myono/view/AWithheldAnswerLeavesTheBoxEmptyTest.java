package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.ui.ExtendedModelMap;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.expression.ThymeleafEvaluationContext;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.templateresolver.StringTemplateResolver;
import org.thymeleaf.web.IWebExchange;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

import app.myono.controller.DashboardCommentController;
import app.myono.dto.GymCoachReply;
import app.myono.model.DashboardBox;
import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.CoachTopicPolicy;
import app.myono.service.DashboardCommentService;

/**
 * Dopo una risposta trattenuta il riquadro resta vuoto: niente avviso, e niente bottone per riprovare.
 *
 * <p>Il bottone «Riprova» è la via d'uscita da un errore passeggero del fornitore. Una risposta
 * trattenuta non lo è: è stata pagata, il suo segno è scritto con i fatti di cui parlava (scan
 * S-105), e riprovare con gli stessi fatti darebbe la stessa risposta - un bottone che non fa
 * niente. E dal 06/10 nemmeno l'avviso: la home di Davide alle 07:43 diceva «Questa risposta toccava
 * diete, farmaci…» sopra al monitor, e Luca: <i>«MAI un messaggio del genere»</i>. Prima la risposta si
 * riscrive (SafeRewrite); quella che nemmeno così passa lascia il riquadro com'è alla visita dopo, vuoto.
 * Il frammento si rende davvero, con il modello che scrive il controller vero: una condizione si prova
 * solo guardando cosa esce.
 */
class AWithheldAnswerLeavesTheBoxEmptyTest {

    private static final String CALL =
            "<th:block th:replace=\"~{fragments/box-comment :: comment}\"></th:block>";

    private static String render(String errorKey) {
        var model = new HashMap<String, Object>();
        model.put("box", DashboardBox.LOAD);
        model.put("boxAdvice", null);
        model.put("boxCommentError", errorKey);
        model.put("boxCommentPending", false);
        return render(model);
    }

    static String render(java.util.Map<String, Object> model) {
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
        model.forEach(context::setVariable);
        return engine.process(CALL, context);
    }

    @Test
    @DisplayName("dopo un errore del fornitore c'è il bottone per riprovare")
    void aProviderErrorCanBeRetried() {
        assertThat(render("dashboard.comment.error.providerDown"))
                .contains("action=\"/dashboard/comment/load\"");
    }

    @Test
    @DisplayName("dopo una risposta trattenuta il riquadro resta vuoto: niente avviso, niente bottone")
    void aWithheldAnswerLeavesTheBoxEmpty() {
        UUID athlete = UUID.randomUUID();
        DashboardCommentService comments = mock(DashboardCommentService.class);
        when(comments.generate(eq(athlete), eq(DashboardBox.LOAD), anyBoolean()))
                .thenReturn(GymCoachReply.unavailable(CoachTopicPolicy.WITHHELD_KEY));
        when(comments.stored(any())).thenReturn(new HashMap<>());
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.get()).thenReturn(new CurrentUser(athlete, "d@example.com", "Davide", Role.USER));
        ExtendedModelMap model = new ExtendedModelMap();

        new DashboardCommentController(comments, currentUser, org.mockito.Mockito.mock(app.myono.service.PainFollowUp.class), org.mockito.Mockito.mock(app.myono.service.AthleteClock.class), new app.myono.service.AthleteTouches(), org.mockito.Mockito.mock(app.myono.service.AiBudgetGuard.class)).comment("load", true, true, model);
        String markup = render(model);

        assertThat(markup).doesNotContain(CoachTopicPolicy.WITHHELD_KEY).doesNotContain("alert-error");
        assertThat(markup).doesNotContain("action=\"/dashboard/comment/load\"");
        assertThat(markup).contains("is-empty");
    }
}
