package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Locale;
import java.util.regex.Pattern;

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

import app.hybrx.dto.HealthStepsView;

/**
 * I passi sulla home non dipendono dall'avere allenamenti.
 *
 * <p>La casella era stata messa dentro alla griglia del blocco carico, e quel blocco compare solo
 * se {@code summary.hasData()} — cioè solo per chi ha già attività registrate. Quindi chi importava
 * i passi dal telefono senza avere ancora niente di allenamento non vedeva nessuna casella:
 * riferito come <i>"in home non vedo i passi"</i>, con i passi regolarmente importati e visibili in
 * Connessioni. I passi vengono dal telefono, non dagli allenamenti.
 *
 * <p>Due prove, e fanno due lavori diversi. La prima rende il frammento per davvero: dice che la
 * casella sa disegnarsi da sola, fuori dalla griglia, che è la ragione per cui è un frammento. La
 * seconda è un fatto sulla sorgente — c'è un secondo punto di inclusione, e la sua condizione nega
 * {@code summary.hasData()} — ed è la forma giusta per questa metà, perché quello che si verifica è
 * <i>dove</i> il frammento è incluso e con quale guardia, non cosa stampa. Rendere l'intero
 * {@code hero} richiederebbe un {@code DashboardSummary}, un {@code DailyEnergy} e mezza pagina di
 * impalcatura per dire la stessa cosa.
 */
class StepsOnTheHomeDoNotNeedTrainingTest {

    private static final Path HERO =
            Path.of("src/main/resources/templates/fragments/readiness-hero.html");

    @Test
    @DisplayName("la casella si disegna da sola, con il numero e la sua sorgente")
    void theTileStandsOnItsOwn() {
        String tile = render(new HealthStepsView("HEALTH_CONNECT", LocalDate.of(2026, 9, 20),
                "Europe/Rome", 8432, Instant.parse("2026-09-20T18:00:00Z")),
                LocalDate.of(2026, 9, 21));

        assertThat(tile).contains("8432");
        assertThat(tile)
                .as("non è oggi, quindi la casella lo dice con la data invece di spacciarlo per oggi")
                .contains("20/09");
    }

    @Test
    @DisplayName("senza passi importati non c'è nessuna casella, invece di una casella vuota")
    void noStepsNoTile() {
        assertThat(render(null, LocalDate.of(2026, 9, 21))).doesNotContain("tile-value");
    }

    @Test
    @DisplayName("la casella è disegnata anche dove il blocco carico non arriva")
    void thereIsASecondPlaceThatDrawsIt() throws IOException {
        String hero = Files.readString(HERO, StandardCharsets.UTF_8);
        String source = hero.replaceAll("(?s)<!--.*?-->", "");

        var include = Pattern.compile("readiness-hero :: stepsTile").matcher(source);
        int places = 0;
        while (include.find()) {
            places++;
        }
        assertThat(places)
                .as("dentro alla griglia, e di nuovo fuori quando la griglia non c'è")
                .isEqualTo(2);
        assertThat(source)
                .as("e il secondo disegna solo quando il primo non può: senza questa negazione la"
                        + " casella comparirebbe due volte per chi si allena")
                .contains("!summary.hasData()");
    }

    private static String render(HealthStepsView steps, LocalDate today) {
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
        SpringMessageResolver resolver = new SpringMessageResolver();
        resolver.setMessageSource(messages);

        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addTemplateResolver(templates);
        engine.setMessageResolver(resolver);

        MockServletContext servletContext = new MockServletContext();
        IWebExchange exchange = JakartaServletWebApplication
                .buildApplication(servletContext)
                .buildExchange(new MockHttpServletRequest(servletContext),
                        new MockHttpServletResponse());

        WebContext context = new WebContext(exchange, Locale.ITALIAN);
        context.setVariable(
                ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                new ThymeleafEvaluationContext(spring, null));
        context.setVariable("todaySteps", steps);
        context.setVariable("today", today);
        return ((TemplateEngine) engine)
                .process("fragments/readiness-hero", java.util.Set.of("stepsTile"), context);
    }
}
