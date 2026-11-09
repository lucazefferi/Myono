package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;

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


import app.hybrx.dto.PlanDraftView;
import app.hybrx.dto.ScannedSchedule.ScannedExercise;
import app.hybrx.dto.ScannedSchedule.ScannedSet;

/**
 * La proposta di Hybrx arriva davvero dentro al modulo.
 *
 * <p><b>Segnalato così:</b> <i>"quando clicco crea una nuova scheda e poi clicco «me la scrive
 * Hybrx» non succede nulla, parte l'animazione ma poi rimango sulla stessa pagina, anche se esco
 * non trovo nessuna scheda"</i>.
 *
 * <p><b>E il guasto era nel nome della vista, che nessuna prova guardava.</b> Il controller
 * rispondeva {@code "fragments/plan-create :: steps(${draft})"}: un frammento con un parametro
 * posizionale. Dentro una pagina quella forma funziona; come <em>nome di vista</em> no, perché lì
 * Thymeleaf pretende parametri con il nome — <i>"parameters in a view specification must be named
 * (non-synthetic)"</i> — e su uno posizionale solleva. Cioè la risposta era un 500. HTMX su un 500
 * non scambia niente, quindi dopo l'attesa la pagina restava identica: nessun errore a schermo,
 * nessuna scheda, e l'impressione che il bottone non fosse collegato a niente.
 *
 * <p>La forma giusta è quella che usano tutti gli altri tredici frammenti restituiti dai controller
 * qui dentro: nessun parametro, e i dati nel modello.
 *
 * <p><b>Questa classe rende la vista attraverso il RISOLUTORE</b>, non con il motore dei template,
 * e questa è metà del suo valore. {@code PlanFromHybrxTest} rende lo stesso frammento passandogli
 * il parametro a mano, ed era verde mentre la pagina era rotta: il pezzo che si spezzava non era il
 * frammento, era il nome della vista, e l'unico modo di provarlo è farlo risolvere.
 */
class TheProposalReachesThePageTest {

    private static final PlanDraftView PROPOSTA = new PlanDraftView("Spinte verticali", null,
            List.of(new ScannedExercise("Military press",
                    List.of(new ScannedSet("8", new BigDecimal("40"), (short) 90)), null)));

    @Test
    @DisplayName("il nome della vista si risolve, e il frammento esce con dentro la proposta")
    void theViewNameResolvesAndCarriesTheProposal() throws Exception {
        MockServletContext servletContext = new MockServletContext();
        GenericWebApplicationContext spring = new GenericWebApplicationContext(servletContext);
        spring.refresh();
        // ThymeleafView cerca il contesto Spring dove lo cerca DispatcherServlet: se non lo trova,
        // la resa non parte nemmeno.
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
        SpringMessageResolver copy = new SpringMessageResolver();
        copy.setMessageSource(messages);

        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addTemplateResolver(templates);
        engine.setMessageResolver(copy);

        ThymeleafViewResolver resolver = new ThymeleafViewResolver();
        resolver.setTemplateEngine(engine);
        resolver.setApplicationContext(spring);
        resolver.setCharacterEncoding("UTF-8");

        View view = resolver.resolveViewName(TrainingPlanController.PLAN_CREATE_STEPS, Locale.ITALIAN);
        assertThat(view).as("il nome della vista si risolve in qualcosa").isNotNull();

        MockHttpServletRequest request = new MockHttpServletRequest(servletContext);
        MockHttpServletResponse response = new MockHttpServletResponse();
        view.render(Map.of("draft", PROPOSTA), request, response);
        String html = response.getContentAsString();

        assertThat(html)
                .as("il blocco che HTMX rimpiazza")
                .contains("id=\"plan-create-steps\"")
                .as("il nome che Myono ha proposto, gia' dentro al campo")
                .contains("Spinte verticali")
                .as("e l'esercizio, con la sua serie")
                .contains("Military press");
    }

    /**
     * <b>E nessun altro nome di vista porta parametri.</b> La stessa forma solleva ovunque la si
     * scriva, e il guasto che produce non si vede: una risposta 500 a una richiesta HTMX lascia la
     * pagina esattamente com'era. Vale la pena tenerla fuori da tutti e non solo da quello che l'ha
     * già pagata.
     *
     * <p>I commenti si tolgono prima di cercare: quello appena scritto sopra la costante
     * <em>spiega</em> la forma sbagliata, quindi la contiene. È la trappola scritta in
     * {@code CLAUDE.md}, e morde sempre sulle verifiche di assenza come questa.
     */
    @Test
    @DisplayName("nessun controller restituisce un frammento con parametri")
    void noControllerReturnsAFragmentWithParameters() throws IOException {
        Path controllers = Path.of("src/main/java/app/hybrx/controller");
        Pattern conParametri = Pattern.compile("\"[^\"]*::\\s*\\w+\\(");

        try (Stream<Path> files = Files.list(controllers)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                String source = Files.readString(file, StandardCharsets.UTF_8)
                        .replaceAll("(?s)/\\*.*?\\*/", "")
                        .replaceAll("(?m)//.*$", "");
                assertThat(conParametri.matcher(source).find())
                        .as("%s: un nome di vista con parametri risponde 500, in silenzio",
                                file.getFileName())
                        .isFalse();
            }
        }
    }
}
