package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.hybrx.dto.PlanExerciseView;
import app.hybrx.dto.TrainingPlanView;
import java.time.Instant;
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
 * Una scheda che non esiste ancora, e i tre comandi che non le appartengono.
 *
 * <p><i>"Non ha senso avere comandi per eseguire eliminare e modificare una scheda che NON ESISTE
 * ANCORA"</i>. Il "+" della libreria crea la riga e porta dritto nell'editor, quindi la prima cosa
 * che si vedeva di una scheda nuova erano "Esegui" spento, "Elimina" rosso e "Modifica" su zero
 * esercizi.
 *
 * <p>Il test rende davvero il frammento e guarda cosa esce, invece di cercare una riga nel file:
 * l'inclusione e la condizione sullo stesso tag e' l'errore classico di questo progetto, e
 * renderebbe il blocco comunque con il sorgente perfettamente giusto da leggere.
 */
class UnbornPlanTest {

    private static final String CALL =
            "<th:block th:replace=\"~{fragments/plan-builder :: builder}\"></th:block>";

    private static TrainingPlanView empty() {
        return new TrainingPlanView(UUID.randomUUID(), "Scheda", List.of(), 0, Instant.now());
    }

    private static TrainingPlanView withOneExercise() {
        return new TrainingPlanView(UUID.randomUUID(), "Push Day",
                List.of(new PlanExerciseView(UUID.randomUUID(), "Panca piana", null, List.of())),
                0, Instant.now());
    }

    /** Il frammento reso, con addosso solo quello che gli serve per stare in piedi. */
    private static String render(TrainingPlanView plan) {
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
        // Fuori da Spring MVC nessuno lo mette nel modello, e senza SpEL non ha dove valutare.
        context.setVariable(
                ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                new ThymeleafEvaluationContext(spring, null));
        context.setVariable("plan", plan);
        // Le due porte del modello sono un'altra storia: chiuse, cosi' resta la scheda e basta.
        context.setVariable("scanAvailable", false);
        context.setVariable("writeAvailable", false);
        return engine.process(CALL, context);
    }

    @Test
    @DisplayName("su una scheda vuota non c'e' niente da eseguire, eliminare o modificare")
    void anEmptyScheduleHasNoCommands() {
        String markup = render(empty());

        assertThat(markup)
                .as("la fila dei tre comandi non viene disegnata affatto")
                .doesNotContain("plan-actions");
        assertThat(markup)
                .as("al suo posto la riga che dice cosa fare, e la via d'uscita")
                .contains("plan-unborn")
                .contains("/delete");
    }

    @Test
    @DisplayName("basta un esercizio perche' i tre comandi tornino")
    void oneExerciseBringsThemBack() {
        String markup = render(withOneExercise());

        assertThat(markup)
                .as("esegui, elimina e modifica su una scheda che ormai esiste")
                .contains("plan-actions");
        assertThat(markup).doesNotContain("plan-unborn");
    }

    @Test
    @DisplayName("il numero di serie si imposta insieme al nome dell'esercizio")
    void theSetsCountIsOnTheAddRow() {
        String markup = render(empty());

        assertThat(markup)
                .as("il campo viaggia con il modulo che aggiunge l'esercizio")
                .contains("name=\"sets\"")
                .contains("plan-add-sets");
    }
}
