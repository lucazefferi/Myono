package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.context.support.GenericWebApplicationContext;
import org.springframework.web.servlet.View;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.messageresolver.SpringMessageResolver;
import org.thymeleaf.spring6.view.ThymeleafViewResolver;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import app.myono.dto.CalorieBalance;
import app.myono.dto.MacroTargetForm;
import app.myono.dto.NutritionDay;

/**
 * La carta della nutrizione, resa, quando le calorie scritte e i macro non tornano.
 *
 * <p>S-078: con 2000 kcal scritte a mano le barre sommavano 2744 kcal e la carta non diceva niente -
 * sembrava un conto sbagliato dell'applicazione. Davide, 25/09: oltre 100 kcal di differenza
 * <i>«compare un avviso ben visibile»</i>. Resa e non letta, perché l'avviso porta due numeri dal
 * modello e un'espressione sbagliata tronca la carta con stato 200. La carta resa si scrive anche in
 * {@code target/}, per guardarla.
 */
class TheNutritionCardWarnsWhenTargetsDisagreeTest {

    private static final Path OUT = Path.of("target/nutrizione");

    @Test
    @DisplayName("calories and macros more than 100 kcal apart: the card says both numbers")
    void theWarningNamesBothNumbers() throws Exception {
        String html = render(new NutritionDay.Targets(2000, 400, 150, 80, true, true));
        Files.createDirectories(OUT);
        Files.writeString(OUT.resolve("avviso.html"), html);

        assertThat(html).contains("nutrition-apart")
                .contains("Obiettivo 2000 kcal, ma i tuoi macronutrienti ne fanno 2920.");
        assertThat(html).as("la carta arriva in fondo").contains("data-macro-goals");
    }

    @Test
    @DisplayName("and nothing when they agree")
    void noWarningWhenTheyAgree() throws Exception {
        assertThat(render(new NutritionDay.Targets(2920, 400, 150, 80, true, false)))
                .doesNotContain("nutrition-apart")
                .contains("data-macro-goals");
    }

    private static String render(NutritionDay.Targets targets) throws Exception {
        return render(model(targets));
    }

    /** The card, rendered from a model: also {@code TheCalorieBarFollowsTheBigFigureTest}'s. */
    static String render(Map<String, Object> model) throws Exception {
        MockServletContext servletContext = new MockServletContext();
        GenericWebApplicationContext spring = new GenericWebApplicationContext(servletContext);
        spring.refresh();
        servletContext.setAttribute(
                org.springframework.web.context.WebApplicationContext
                        .ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, spring);

        ClassLoaderTemplateResolver templates = new ClassLoaderTemplateResolver();
        templates.setPrefix("templates/");
        templates.setSuffix(".html");
        templates.setTemplateMode(TemplateMode.HTML);
        templates.setCharacterEncoding("UTF-8");

        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        SpringMessageResolver resolver = new SpringMessageResolver();
        resolver.setMessageSource(messages);

        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addTemplateResolver(templates);
        engine.setMessageResolver(resolver);

        ThymeleafViewResolver views = new ThymeleafViewResolver();
        views.setTemplateEngine(engine);
        views.setApplicationContext(spring);
        views.setCharacterEncoding("UTF-8");

        View view = views.resolveViewName("fragments/nutrition-card :: nutritionCard", Locale.ITALIAN);
        MockHttpServletRequest request = new MockHttpServletRequest(servletContext);
        MockHttpServletResponse response = new MockHttpServletResponse();
        view.render(model, request, response);
        return response.getContentAsString();
    }

    private static Map<String, Object> model(NutritionDay.Targets targets) {
        Map<String, Object> model = new HashMap<>();
        model.put("nutrition", new NutritionDay(LocalDate.of(2026, 9, 25), List.of(), targets));
        model.put("nutritionEstimateAvailable", true);
        model.put("nutritionEstimate", new NutritionDay.Targets(2584, 340, 144, 72, false, false));
        model.put("macroTargets", new MacroTargetForm(2000, 150, 400, 80));
        model.put("nutritionHistory", List.of());
        model.put("nutritionBalance", new CalorieBalance(0, 0, 0));
        // Il formatore del modello, che la pagina vera ha sempre (ThemeAdvice): dal 14/11 il modulo del pasto scrive i giorni
        // di «Registra un pasto passato» con lui.
        model.put("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));
        return model;
    }
}
