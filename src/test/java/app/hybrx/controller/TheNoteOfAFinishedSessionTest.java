package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.expression.ThymeleafEvaluationContext;
import org.thymeleaf.spring6.messageresolver.SpringMessageResolver;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.IWebExchange;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

import app.hybrx.dto.WorkoutExerciseLogView;
import app.hybrx.dto.WorkoutSessionView;
import app.hybrx.dto.WorkoutSetLogView;

/**
 * La nota della seduta, quando la seduta è finita.
 *
 * <p><b>Chiesto così:</b> <i>"note della sessione non deve essere una input ma solo il testo che
 * eventualmente ho messo prima di chiudere la sessione"</i>. Nel riepilogo restava disegnato il
 * campo — riquadro, bordo acceso, <i>"C'è qualcosa da ricordare di oggi?"</i> — cioè un invito a
 * scrivere su un allenamento che non accetta più niente. Era {@code readonly}, che si scopre solo
 * provando a scriverci.
 *
 * <p>Resa e non letta: quello che si vuole sapere è cosa arriva nella pagina, e {@code th:unless}
 * letto nel sorgente non lo dice — una condizione sbagliata renderebbe comunque il campo, e il
 * template continuerebbe a contenere la riga giusta.
 */
class TheNoteOfAFinishedSessionTest {

    private static final Instant STARTED = Instant.parse("2026-09-19T17:00:00Z");
    private static final Instant ENDED = Instant.parse("2026-09-19T18:10:00Z");

    /** A seduta finita la nota si legge come testo, e il campo non c'è. */
    @Test
    @DisplayName("finita: la nota e' testo, non un campo")
    void aFinishedSessionShowsTheNoteAsText() {
        String html = render(ENDED, "Spalla destra indolenzita.");

        assertThat(html)
                .as("il testo che era stato scritto prima di chiudere")
                .contains("Spalla destra indolenzita.")
                .as("e nessun campo da compilare su un allenamento che non accetta piu' niente")
                .doesNotContain("<textarea")
                .doesNotContain("name=\"notes\"");
    }

    /**
     * Senza nota non si disegna niente: il riquadro vuoto era tutto quello che diceva «qui non hai
     * scritto niente», e non vale un terzo di schermo nel riepilogo.
     */
    @Test
    @DisplayName("finita e senza nota: non si disegna niente")
    void withoutANoteThereIsNothingToShow() {
        String html = render(ENDED, null);

        assertThat(html)
                .as("nessun titolo che annuncia una nota che non c'e'")
                .doesNotContain("session-note-title")
                .doesNotContain("session-note-text")
                .doesNotContain("<textarea");
    }

    /** Mentre l'allenamento è in corso il campo c'è, ed è il campo di sempre. */
    @Test
    @DisplayName("in corso: il campo c'e', e si salva uscendo dal campo")
    void aRunningSessionStillHasTheField() {
        String html = render(null, null);

        assertThat(html)
                .as("il campo, con il suo salvataggio automatico")
                .contains("<textarea")
                .contains("name=\"notes\"")
                .as("e il bottone, che e' l'unica strada senza JavaScript")
                .contains("class=\"btn btn-secondary\"");
    }

    /** Il tracker reso davvero, con addosso solo quello che gli serve per stare in piedi. */
    private static String render(Instant finishedAt, String notes) {
        ClassLoaderTemplateResolver templates = new ClassLoaderTemplateResolver();
        templates.setPrefix("templates/");
        templates.setSuffix(".html");
        templates.setTemplateMode(TemplateMode.HTML);
        templates.setCharacterEncoding("UTF-8");
        templates.setOrder(1);

        GenericApplicationContext spring = new GenericApplicationContext();
        spring.refresh();

        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");

        SpringMessageResolver copy = new SpringMessageResolver();
        copy.setMessageSource(messages);

        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addTemplateResolver(templates);
        engine.setMessageResolver(copy);

        MockServletContext servletContext = new MockServletContext();
        IWebExchange exchange = JakartaServletWebApplication
                .buildApplication(servletContext)
                .buildExchange(
                        new MockHttpServletRequest(servletContext), new MockHttpServletResponse());

        WebContext context = new WebContext(exchange, Locale.ITALIAN);
        context.setVariable(
                ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                new ThymeleafEvaluationContext(spring, null));
        context.setVariable("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome")));
        context.setVariable("workout", workout(finishedAt, notes));
        return ((TemplateEngine) engine).process("fragments/workout-tracker",
                java.util.Set.of("tracker"), context);
    }

    private static WorkoutSessionView workout(Instant finishedAt, String notes) {
        WorkoutSetLogView set = new WorkoutSetLogView(UUID.randomUUID(), (short) 1,
                "8", null, (short) 90, "8", null, (short) 90, true);
        WorkoutExerciseLogView exercise = new WorkoutExerciseLogView(UUID.randomUUID(),
                "Panca piana", null, null, false, null, false, List.of(set));
        return new WorkoutSessionView(UUID.randomUUID(), UUID.randomUUID(), "Push Day",
                STARTED, finishedAt, notes, null, false, List.of(exercise));
    }
}
