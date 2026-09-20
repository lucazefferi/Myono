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
 * La domanda di fine allenamento: <i>"li tieni nella scheda?"</i>.
 *
 * <p><b>Dov'era:</b> sopra a tutte le carte degli esercizi, in cima al tracker. Il bottone «Termina
 * Allenamento» sta in coda alla pagina e la risposta rimpiazza il tracker senza muovere lo
 * scorrimento, quindi si finiva l'allenamento e davanti restava il riepilogo del coach, con la
 * domanda fuori dallo schermo dietro a sei tabelle: <i>"e a fine allenamento dove mi chiedi se
 * tenere o meno l'esercizio?"</i>. Da nessuna parte che si vedesse.
 *
 * <p>Resa e non letta: la posizione di un blocco nel sorgente non è la posizione nella pagina —
 * gli esercizi arrivano da un ciclo, e leggere il template non dice dove finiscono.
 */
class TheQuestionAtTheEndOfTheWorkoutTest {

    /** C'è, e sta <b>dopo</b> l'ultimo esercizio: dove si è quando si finisce. */
    @Test
    @DisplayName("la domanda sta in fondo, sotto agli esercizi")
    void itComesAfterTheExercises() {
        String html = render();

        int domanda = html.indexOf("session-adopt");
        assertThat(domanda).as("la domanda c'e'").isGreaterThan(0);
        assertThat(domanda)
                .as("e sta dopo l'ultima carta di esercizio, non sopra a tutte")
                .isGreaterThan(html.lastIndexOf("class=\"card session-exercise\""));
        assertThat(html)
                .as("con l'esercizio aggiunto, spuntato")
                .contains("name=\"keep\"")
                .contains("Prova");
    }

    /**
     * Il nome è una {@code <label for>} <b>accanto</b> alla casella, non una {@code <label>} che
     * avvolge tutto: avvolgendo prende la regola globale delle etichette — condensata, maiuscola,
     * spaziata — e «Prova» si legge PROVA, come un'insegna invece che come il nome di una cosa.
     */
    @Test
    @DisplayName("il nome dell'esercizio non e' un'insegna")
    void theNameIsNotASign() {
        String html = render();
        int inizio = html.indexOf("adopt-row");
        // Ristretta alla riga, non "in tutta la pagina": di <label> che avvolgono ce ne sono
        // altrove, e sono al loro posto.
        String riga = html.substring(inizio, html.indexOf("</li>", inizio));

        assertThat(riga)
                .as("la casella e la sua etichetta, affiancate")
                .contains("type=\"checkbox\"")
                .contains("<label class=\"adopt-name\" for=")
                .as("e nessuna <label> che avvolge la casella")
                .doesNotContain("<label>");
    }

    private static String render() {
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

        WorkoutSetLogView done = new WorkoutSetLogView(UUID.randomUUID(), (short) 1,
                "8", null, (short) 90, "8", null, (short) 90, true);
        WorkoutSetLogView addedSet = new WorkoutSetLogView(UUID.randomUUID(), (short) 1,
                null, null, null, "5", new java.math.BigDecimal("5"), (short) 90, true);
        WorkoutExerciseLogView planned = new WorkoutExerciseLogView(UUID.randomUUID(),
                "Distensioni sopra la testa", null, null, false, null, false, List.of(done));
        WorkoutExerciseLogView added = new WorkoutExerciseLogView(UUID.randomUUID(),
                "Prova", null, null, true, null, false, List.of(addedSet));
        context.setVariable("workout", new WorkoutSessionView(UUID.randomUUID(), UUID.randomUUID(),
                "Push Day", Instant.parse("2026-09-20T17:00:00Z"),
                Instant.parse("2026-09-20T18:05:00Z"), null, null, true, List.of(planned, added)));
        return ((TemplateEngine) engine).process("fragments/workout-tracker",
                java.util.Set.of("tracker"), context);
    }
}
