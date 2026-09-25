package app.hybrx.controller;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;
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
 * La durata di una seduta scritta dopo, nel tracker, reso (S-080, Davide 25/09).
 *
 * <p>Una seduta registrata a posteriori durava i tre minuti fra il primo e l'ultimo tocco, e valeva
 * 78 kcal invece di circa 236. La casella sta sotto a «quando si è svolto», solo mentre la seduta è
 * aperta - «Termina» la chiude con quella - e mostra la durata già scritta. Il tracker reso si
 * scrive anche in {@code target/}, per guardarlo.
 */
class TheStatedDurationSitsUnderTheDateTest {

    @Test
    @DisplayName("an open workout offers the duration, filled with what the athlete wrote")
    void anOpenWorkoutOffersIt() throws Exception {
        String html = render(null, 60);
        java.nio.file.Files.createDirectories(java.nio.file.Path.of("target/durata"));
        java.nio.file.Files.writeString(java.nio.file.Path.of("target/durata/tracker.html"), html);

        assertThat(html).contains("/duration\"")
                .containsPattern("name=\"minutes\"[^>]*value=\"60\"")
                .contains("Quanto è durato")
                .containsPattern("name=\"minutes\"[^>]*placeholder=\"min\"")
                .as("e la riga sotto l'orologio non dice piu' che e' lui la durata registrata")
                .contains("Verrà registrata la durata che hai scritto: 60 minuti.")
                .doesNotContain("la durata che verra' registrata");
    }

    @Test
    @DisplayName("a finished one does not: its duration is already written")
    void aFinishedOneDoesNot() {
        assertThat(render(Instant.parse("2026-09-20T18:00:00Z"), null)).doesNotContain("/duration\"");
    }

    private static String render(Instant finishedAt, Integer statedMinutes) {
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
        IWebExchange exchange = JakartaServletWebApplication.buildApplication(servletContext)
                .buildExchange(new MockHttpServletRequest(servletContext),
                        new MockHttpServletResponse());

        WebContext context = new WebContext(exchange, Locale.ITALIAN);
        context.setVariable(
                ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                new ThymeleafEvaluationContext(spring, null));
        context.setVariable("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome")));

        List<WorkoutSetLogView> sets = List.of(
                new WorkoutSetLogView(UUID.randomUUID(), (short) 1, "8", null, (short) 90,
                        "8", null, (short) 90, true),
                new WorkoutSetLogView(UUID.randomUUID(), (short) 2, "8", null, (short) 90,
                        "8", null, (short) 90, false));
        WorkoutExerciseLogView one = new WorkoutExerciseLogView(UUID.randomUUID(),
                "Distensioni sopra la testa con manubri", "Spalla destra un po' tesa.", null,
                false, null, false, sets);
        WorkoutExerciseLogView two = new WorkoutExerciseLogView(UUID.randomUUID(),
                "Piegamenti sulle braccia", null, null, false, null, false, sets);
        context.setVariable("workout", new WorkoutSessionView(UUID.randomUUID(), "Push Day",
                Instant.parse("2026-09-20T17:00:00Z"), finishedAt, null, null, false,
                List.of(one, two), statedMinutes));
        return ((TemplateEngine) engine).process("fragments/workout-tracker",
                java.util.Set.of("tracker"), context);
    }
}
