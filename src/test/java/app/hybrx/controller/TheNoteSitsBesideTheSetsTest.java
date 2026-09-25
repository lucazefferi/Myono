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
 * La nota dell'esercizio sta <b>accanto</b> al modulo delle serie, non dentro.
 *
 * <p>La nota c'è stata, è stata tolta su richiesta, ed è tornata quando si è visto che la colonna
 * era rimasta: <i>"se adibisce la colonna per le note esercizio ci deve essere anche il campo a
 * front-end"</i>. Rimetterla vuol dire rimettere un secondo {@code <form>} dentro alla carta, ed è
 * esattamente la forma che su questa schermata è già costata una sessione: un {@code <form>} dentro
 * a un altro non è HTML valido, il browser butta via quello interno <b>in silenzio</b> e quello che
 * viene dopo resta attaccato a ciò che avanza. Con il bottone «rimuovi esercizio» il risultato era
 * che premere «rimuovi» <i>salvava</i>.
 *
 * <p>Niente va in rosso quando succede, e il template si legge benissimo lo stesso — per questo la
 * prova rende la carta e guarda dove cadono le chiusure, invece di cercare due stringhe nel
 * sorgente.
 */
class TheNoteSitsBesideTheSetsTest {

    /** Il modulo delle serie si chiude prima che quello della nota cominci. */
    @Test
    @DisplayName("il modulo della nota comincia dopo che quello delle serie si e' chiuso")
    void theNoteFormIsNotNestedInTheSetsForm() {
        String html = render();
        String carta = html.substring(html.indexOf("class=\"card session-exercise\""));

        int serie = carta.indexOf("session-exercise-form");
        int nota = carta.indexOf("session-exercise-note");
        assertThat(serie).as("il modulo delle serie").isGreaterThan(0);
        assertThat(nota).as("il modulo della nota").isGreaterThan(serie);
        assertThat(carta.indexOf("</form>", serie))
                .as("e fra i due c'e' una chiusura: sono fratelli, non uno dentro l'altro")
                .isLessThan(nota);
    }

    /**
     * E la nota si salva come tutto il resto della schermata: uscendo dal campo, senza un bottone
     * da premere — <i>"non mi piace il bottone salva nota, e poi deve stare a destra"</i>. Quello
     * che la nota è partita lo dice l'avviso in cima alla pagina, perché sullo schermo non cambia
     * nient'altro: il testo l'ha scritto l'atleta e resta lì dov'è.
     *
     * <p>Il bottone resta nel markup, marcato, e lo nasconde lo script: senza JavaScript non c'è
     * nemmeno il salvataggio automatico, e un campo senza via d'uscita è una nota buttata via in
     * silenzio.
     *
     * <p>La conferma è l'avviso che compare in cima alla pagina, che esisteva già — <i>"già esce
     * nota salvata come toast, mantieni quello"</i>.
     */
    @Test
    @DisplayName("la nota si salva uscendo dal campo, e il bottone lo nasconde lo script")
    void theNoteSavesOnBlur() {
        String html = render();
        String modulo = html.substring(html.indexOf("session-exercise-note"));
        modulo = modulo.substring(0, modulo.indexOf("</form>"));

        assertThat(modulo)
                .as("si salva da solo")
                .contains("data-autosave")
                .contains("hx-trigger=\"blur changed\"")
                .as("senza ridisegnare la carta sotto le dita di chi scrive")
                .contains("hx-swap=\"none\"")
                .as("il bottone resta nel markup, ma marcato: lo nasconde app.js e mai il foglio"
                        + " di stile, perche' senza script non c'e' nemmeno il salvataggio"
                        + " automatico")
                .contains("type=\"submit\" data-autosave-fallback")
                .as("e a dirlo e' l'avviso in cima alla pagina, quello che c'era gia': sta dentro"
                        + " al modulo perche' e' li' che lo script lo trova dopo la risposta, ma a"
                        + " schermo e' fisso in alto")
                .contains("class=\"note-saved\" hidden");
    }

    /** The tracker rendered in Italian around one workout: also {@code AFinishedWorkoutIsItsRecapTest}'s. */
    static String render(WorkoutSessionView workout) {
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
        context.setVariable("workout", workout);
        context.setVariable("trends", java.util.Map.of());
        return ((TemplateEngine) engine).process("fragments/workout-tracker",
                java.util.Set.of("tracker"), context);
    }

    private static String render() {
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
        return render(new WorkoutSessionView(UUID.randomUUID(), "Push Day",
                Instant.parse("2026-09-20T17:00:00Z"), null, null, null, false,
                List.of(one, two), null));
    }
}
