package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.support.GenericWebApplicationContext;
import org.springframework.web.servlet.View;
import org.thymeleaf.extras.springsecurity6.dialect.SpringSecurityDialect;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.messageresolver.SpringMessageResolver;
import org.thymeleaf.spring6.view.ThymeleafViewResolver;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import app.hybrx.dto.AthleteProfile;
import app.hybrx.dto.GoalsForm;
import app.hybrx.dto.ProfileForm;
import app.hybrx.model.Accent;
import app.hybrx.model.AthleteGoal;
import app.hybrx.model.Lifestyle;
import app.hybrx.model.OnboardingStep;
import app.hybrx.model.Sex;
import app.hybrx.model.SupportedLanguage;
import app.hybrx.model.Theme;
import app.hybrx.service.OnboardingService;

/**
 * Ogni schermata della configurazione guidata si rende, e si rende tutta.
 *
 * <p>Sono undici schermate che **nessuno rivede mai**: si attraversano una volta sola, il giorno
 * dell'iscrizione, e chi lavora al progetto le ha già attraversate. Un difetto lì dentro non viene
 * riferito da nessuno — lo incontra solo chi si sta iscrivendo, cioè esattamente la persona che non
 * ha ancora un motivo per scrivere a qualcuno invece di chiudere la scheda.
 *
 * <p>Quindi si rendono qui, tutte, a ogni build. E si rendono <b>intere</b>: il modo in cui questa
 * applicazione si rompe più spesso è una pagina che si tronca a metà <b>con stato 200</b> — un
 * frammento a parametri dentro al {@code <main>}, un {@code #{...}} annidato — e sopra al taglio
 * sembra tutto a posto.
 *
 * <p>Le immagini che questo test scrive in {@code target/onboarding} sono l'altra metà: una regola
 * di disegno si verifica guardandola, e queste schermate non le guarda nessuno.
 */
class EveryOnboardingStepRendersTest {

    /** Dove finiscono le pagine rese, per poterle guardare. */
    private static final Path OUT = Path.of("target/onboarding");

    @Test
    @DisplayName("tutte e undici le schermate si rendono intere")
    void everyStepRendersWhole() throws Exception {
        Files.createDirectories(OUT);

        for (OnboardingStep step : OnboardingStep.values()) {
            String main = render(step);

            assertThat(main)
                    .as(step.id() + ": la pagina si è troncata, e una pagina troncata arriva con"
                            + " stato 200 — nessuno se ne accorge se non rendendola")
                    .contains("</main>");
            assertThat(main)
                    .as(step.id() + ": il guscio della procedura non c'è")
                    .contains("onboarding-card");
            // La barra in basso non si disegna durante la configurazione: è una strada sola, e
            // cinque destinazioni in mezzo allo schermo sono un invito ad abbandonarla.
            assertThat(main)
                    .as(step.id() + ": la barra in basso non ha niente da fare qui")
                    .doesNotContain("class=\"bottom-bar\"");
            if (step == OnboardingStep.GYM) {
                // Stessa lezione della schermata delle discipline: un banco che non semina
                // l'elenco rende un <select> vuoto ed è verde su un controllo senza scelte
                // dentro. La prima voce è "decide il coach", che è anche il valore di partenza.
                assertThat(main)
                        .as("le divisioni si disegnano, e la prima è quella che non sceglie")
                        .contains("Decidi tu, Hybrx")
                        .contains("Spinta / trazione / gambe")
                        .contains("name=\"days\"")
                        .as("e che tipo di scheda vuole ottenere, che è un'altra domanda")
                        .contains("Mettere massa")
                        .contains("name=\"focus\"");
            }
            if (step == OnboardingStep.SPORTS) {
                // Il banco passava un modulo vuoto, quindi l'elenco delle discipline non si
                // disegnava affatto e la prova era verde su una schermata senza niente dentro.
                // Un banco che non puo' vedere il guasto non e' una conferma.
                assertThat(main)
                        .as("le discipline si disegnano, e con loro i campi del livello")
                        .contains("discipline-pick")
                        .contains("discipline-level")
                        .as("il titolo che rende il livello una sezione invece di due caselle")
                        .contains("Il tuo livello")
                        .as("i due passi, che sono due domande diverse")
                        .contains("3:40")
                        .contains("4:15")
                        .contains("110");
            }

            Files.writeString(OUT.resolve(step.id() + ".html"),
                    withTheStylesheetInline(main));
        }
    }

    /**
     * La schermata intera, risolta come la risolve il DispatcherServlet.
     *
     * <p>Attraverso {@link ThymeleafViewResolver} e non con il motore nudo, per due ragioni che
     * hanno già fatto danno qui: senza il {@code RequestContext} di Spring, {@code th:field} non
     * ha un {@code BindStatus} e ogni campo di questi moduli muore; e <b>rendere un frammento non
     * dimostra che una vista si risolva</b> — il pezzo che si era rotto una volta era il nome
     * della vista, e solo risolverlo lo trova.
     */
    private static String render(OnboardingStep step) throws Exception {
        MockServletContext servletContext = new MockServletContext();
        GenericWebApplicationContext spring = new GenericWebApplicationContext(servletContext);
        // `#authorization.expression(...)` cerca un gestore nel contesto: senza, non risponde
        // "no", solleva.
        spring.registerBean("webSecurityExpressionHandler",
                org.springframework.security.web.access.expression.DefaultWebSecurityExpressionHandler.class);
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
        // Il guscio chiede se l'atleta e' autenticato per disegnare la barra in basso: senza il
        // dialetto, quella domanda non e' un falso, e' un errore.
        engine.addDialect(new SpringSecurityDialect());

        ThymeleafViewResolver views = new ThymeleafViewResolver();
        views.setTemplateEngine(engine);
        views.setApplicationContext(spring);
        views.setCharacterEncoding("UTF-8");

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("atleta@example.com", "n/a",
                        AuthorityUtils.createAuthorityList("ROLE_USER")));
        try {
            View view = views.resolveViewName("onboarding/" + step.id(), Locale.ITALIAN);
            assertThat(view).as(step.id() + ": il nome della vista si risolve").isNotNull();

            MockHttpServletRequest request = new MockHttpServletRequest(servletContext);
            MockHttpServletResponse response = new MockHttpServletResponse();
            view.render(model(step), request, response);
            return response.getContentAsString();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    /**
     * Quello che il controller mette nel modello, con un atleta a metà strada.
     *
     * <p>A metà strada e non vuoto di proposito: un modulo vuoto non mostra come si vede una
     * risposta già data, e "ce l'hai già" è uno stato che queste schermate sanno dire.
     */
    private static Map<String, Object> model(OnboardingStep step) {
        List<OnboardingService.StepState> progress = new ArrayList<>();
        for (OnboardingStep other : OnboardingStep.values()) {
            if (!other.asksSomething()) {
                continue;
            }
            progress.add(new OnboardingService.StepState(other,
                    other.ordinal() < step.ordinal(), other == step));
        }

        AthleteProfile profile = new AthleteProfile(
                "Luca", "atleta@example.com", LocalDate.of(1990, 5, 14),
                new BigDecimal("78.5"), new BigDecimal("181"), (short) 190,
                SupportedLanguage.ITALIAN, Theme.DARK, Accent.ORANGE, Sex.MALE, Lifestyle.ACTIVE, null,
                new BigDecimal("82"), new BigDecimal("38"), null, "Europe/Rome", true);

        Map<String, Object> model = new java.util.HashMap<>();
        model.put("step", step);
        model.put("stepId", step.id());
        model.put("progress", progress);
        model.put("missing", progress.stream().filter(dot -> !dot.satisfied()).toList());
        model.put("stepCount", progress.size());
        model.put("stepNumber", Math.max(1, (int) progress.stream()
                .takeWhile(dot -> !dot.current()).count() + 1));
        model.put("stepDone", false);
        model.put("previousStepId", step == OnboardingStep.WELCOME ? null : "body");
        model.put("profile", profile);
        model.put("stravaEnabled", true);
        model.put("stravaConnected", false);
        model.put("askHip", false);
        model.put("goalTextAvailable", true);
        model.put("gymWriteAvailable", true);
        model.put("gymWriteDays", 3);
        model.put("gymSplits", app.hybrx.model.GymSplit.values());
        model.put("gymFocuses", app.hybrx.model.GymFocus.values());
        model.put("gymMostDays", 6);
        model.put("goalTextMax", 500);
        model.put("bodyForm", ProfileForm.from(profile));
        model.put("goalsForm", GoalsForm.of(List.of(), new java.math.BigDecimal("74"), List.of(
                new app.hybrx.dto.AthleteDiscipline(app.hybrx.model.SportType.RUNNING,
                        new BigDecimal("35"), 4, null,
                        new app.hybrx.dto.AthleteDiscipline.Level(6, 220, 255, null, null)),
                new app.hybrx.dto.AthleteDiscipline(app.hybrx.model.SportType.STRENGTH,
                        null, 3, null,
                        new app.hybrx.dto.AthleteDiscipline.Level(2, null, null,
                                new BigDecimal("110"), new BigDecimal("80"))))));
        model.put("sexes", Sex.values());
        model.put("lifestyles", Lifestyle.values());
        model.put("categories", AthleteGoal.Category.values());
        model.put("openCategories", List.of());
        model.put("chosenPerArea", Map.of());
        model.put("hasProposal", true);
        model.put("healthEnabled", false);
        model.put("duringSetup", true);
        return model;
    }

    /**
     * La stessa pagina con il foglio di stile dentro invece che linkato.
     *
     * <p>Serve solo a poterla aprire da un file: la CSP qui non c'e', e un {@code <link>} a
     * {@code /css/app.css} da {@code file://} non arriva da nessuna parte.
     */
    private static String withTheStylesheetInline(String html) throws Exception {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"));
        return html.replaceFirst(
                "<link[^>]*href=\"[^\"]*app\\.css[^\"]*\"[^>]*>",
                java.util.regex.Matcher.quoteReplacement("<style>" + css + "</style>"));
    }
}
