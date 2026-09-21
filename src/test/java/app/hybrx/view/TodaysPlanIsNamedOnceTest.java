package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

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

import app.hybrx.dto.PlannedSessionView;
import app.hybrx.dto.TrainingPlanView;
import app.hybrx.model.PlannedStatus;
import app.hybrx.model.SportType;

/**
 * La scheda di oggi è nominata una volta sola, e porta con sé il suo conteggio.
 *
 * <p>Chiesto con una croce sulla riga e una freccia che la manda dentro al riquadro: il nome
 * compariva due volte di fila — «Scheda prevista oggi / Scheda» e subito sotto «Scheda … 8
 * esercizi» — e la seconda riga non aggiungeva altro che il numero. Adesso il numero sta sul
 * riquadro e la riga non c'è.
 *
 * <p>Reso davvero, perché è quello che si guarda: il conteggio arriva dal controller, che lo cerca
 * nella lista che ha già, e quando la scheda di oggi non è fra le tre recenti non c'è numero da
 * dire. In quel caso la riga resta dov'era — non si toglie una riga per una corrispondenza che non
 * si è trovata.
 */
class TodaysPlanIsNamedOnceTest {

    private static final UUID TODAY = UUID.randomUUID();
    private static final UUID OTHER = UUID.randomUUID();

    @Test
    @DisplayName("il riquadro di oggi porta il conteggio e la lista non ripete quella scheda")
    void todaysPlanIsNotRepeatedUnderItself() {
        String card = render(context -> {
            context.setVariable("gymToday", todaySession());
            context.setVariable("gymTodayExercises", 8);
            context.setVariable("plans", List.of(plan(TODAY, "Scheda", 8), plan(OTHER, "Pull Day", 6)));
        });

        assertThat(card).contains("8 esercizi").contains("6 esercizi");
        assertThat(namesInTheList(card))
                .as("la scheda di oggi è già nominata nel riquadro sopra")
                .containsExactly("Pull Day");
        assertThat(todayBox(card))
                .as("e il suo conteggio sta dentro al riquadro, non su una riga sua")
                .contains("8 esercizi");
    }

    @Test
    @DisplayName("se la scheda di oggi non è fra le recenti, nessun numero inventato e nessuna riga tolta")
    void anUnknownCountRemovesNothing() {
        String card = render(context -> {
            context.setVariable("gymToday", todaySession());
            context.setVariable("gymTodayExercises", null);
            context.setVariable("plans", List.of(plan(OTHER, "Pull Day", 6)));
        });

        assertThat(namesInTheList(card)).containsExactly("Pull Day");
        // Ristretto al riquadro: prima della lista c'è anche la spiegazione della carta, che la
        // parola "esercizi" ce l'ha per conto suo. È la trappola di casa - la ricerca di
        // un'assenza che trova il nome dove non c'è l'uso.
        assertThat(todayBox(card))
                .as("il riquadro non dice un numero che non sa")
                .doesNotContain("esercizi");
    }

    /** E senza una scheda prevista la lista è intera, com'è sempre stata. */
    @Test
    @DisplayName("senza scheda prevista oggi la lista non perde niente")
    void withoutATodayPlanTheListIsWhole() {
        String card = render(context -> {
            context.setVariable("gymToday", null);
            context.setVariable("gymTodayExercises", null);
            context.setVariable("plans", List.of(plan(TODAY, "Scheda", 8), plan(OTHER, "Pull Day", 6)));
        });

        assertThat(namesInTheList(card)).containsExactly("Scheda", "Pull Day");
    }

    /** Il riquadro «scheda prevista oggi», dall'apertura del link alla sua chiusura. */
    private static String todayBox(String card) {
        int at = card.indexOf("class=\"plan-today\"");
        assertThat(at).as("il riquadro di oggi è nella carta").isPositive();
        return card.substring(at, card.indexOf("</a>", at));
    }

    private static List<String> namesInTheList(String card) {
        String list = card.substring(card.indexOf("plan-list"));
        var names = new java.util.ArrayList<String>();
        var matcher = java.util.regex.Pattern
                .compile("class=\"plan-entry-name\">([^<]+)<").matcher(list);
        while (matcher.find()) {
            names.add(matcher.group(1));
        }
        return names;
    }

    private static PlannedSessionView todaySession() {
        return new PlannedSessionView(UUID.randomUUID(), SportType.STRENGTH, LocalDate.now(), null,
                null, null, TODAY, "Scheda", null, PlannedStatus.PLANNED, null, null);
    }

    private static TrainingPlanView plan(UUID id, String name, int exercises) {
        return new TrainingPlanView(id, name, null,
                java.util.stream.IntStream.range(0, exercises)
                        .mapToObj(i -> new app.hybrx.dto.PlanExerciseView(
                                UUID.randomUUID(), "Esercizio " + i, null, List.of()))
                        .map(view -> (app.hybrx.dto.PlanExerciseView) view)
                        .toList(),
                exercises, Instant.now());
    }

    private static String render(Consumer<WebContext> model) {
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
        context.setVariable("planCount", 2);
        context.setVariable("workoutCount", 12);
        context.setVariable("lastRunPlanId", OTHER);
        context.setVariable("boxComment", null);
        model.accept(context);
        return ((TemplateEngine) engine).process("fragments/plan-card", Set.of("planCard"), context);
    }

    /** Unused, but it keeps the imports honest about what a plan needs. */
    @SuppressWarnings("unused")
    private static final BigDecimal UNUSED = BigDecimal.ZERO;
}
