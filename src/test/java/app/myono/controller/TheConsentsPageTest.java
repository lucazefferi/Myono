package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.ZoneId;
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
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.expression.ThymeleafEvaluationContext;
import org.thymeleaf.spring6.messageresolver.SpringMessageResolver;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.IWebExchange;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

import app.myono.dto.ConsentRow;
import app.myono.model.PhoneRead;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.HealthConsentService;
import app.myono.service.UserService;

/**
 * «I tuoi consensi» (23/10): la pagina si rende intera, ogni interruttore è un modulo vero verso la sua lettura, e il
 * controller accende e spegne solo quello che conosce.
 *
 * <p>Resa e non letta: un'espressione sbagliata ferma Thymeleaf a metà pagina con uno stato 200
 * (src/main/resources/templates/CLAUDE.md).
 */
class TheConsentsPageTest {

    private static final Instant GIVEN = Instant.parse("2026-10-17T09:00:00Z");
    private static final Instant OFF = Instant.parse("2026-10-22T18:00:00Z");
    private static final Instant RESEARCH_GIVEN = Instant.parse("2026-12-25T09:00:00Z");

    private static List<ConsentRow> rows() {
        return List.of(new ConsentRow(PhoneRead.STEPS, ConsentRow.State.OFF, OFF),
                new ConsentRow(PhoneRead.ENERGY, ConsentRow.State.WAITS, GIVEN),
                new ConsentRow(PhoneRead.SLEEP, ConsentRow.State.NOT_GIVEN, null),
                new ConsentRow(PhoneRead.WORKOUTS, ConsentRow.State.ON, GIVEN),
                new ConsentRow(PhoneRead.LOCATION, ConsentRow.State.ON, null));
    }

    private static String page(Set<String> selectors, Consumer<WebContext> extra) {
        return render("user/consents", selectors, model -> {
            model.setVariable("rows", rows());
            model.setVariable("back", "/privacy");
            model.setVariable("account", new UserService.AccountConsent(GIVEN, "1.22"));
            model.setVariable("policyVersion", "1.22");
            model.setVariable("nativeApp", true);
            model.setVariable("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome"), Locale.ITALIAN));
            extra.accept(model);
        });
    }

    @Test
    @DisplayName("la pagina: ogni stato con la sua riga, un modulo per interruttore, l'account senza interruttore")
    void theWholePageRenders() {
        String html = page(Set.of("main"), model -> { });
        assertThat(html.strip()).as("la pagina arriva fino in fondo").endsWith("</main>");
        assertThat(html)
                .contains("I tuoi consensi").contains("Dal telefono")
                .contains("Spento il 22/10/2026")
                .contains("Si leggono con i passi, che sono spenti")
                .contains("Non ancora concesso: tocca per accenderlo")
                .contains("Concesso il 17/10/2026")
                .contains("La posizione resta sul telefono")
                .as("spento: il modulo chiede di riaccendere")
                .containsPattern("action=\"/consensi/passi\"[\\s\\S]*?name=\"acceso\" value=\"true\"[\\s\\S]*?aria-checked=\"false\"")
                .as("acceso: il modulo chiede di spegnere, e con lo script la risposta va sulla carta")
                .containsPattern("action=\"/consensi/allenamenti\"[\\s\\S]*?hx-target=\"#consensi-telefono\"[\\s\\S]*?"
                        + "name=\"acceso\" value=\"false\"[\\s\\S]*?aria-checked=\"true\"")
                .contains("action=\"/consensi/gps\"")
                .as("le righe ferme non hanno un modulo")
                .doesNotContain("action=\"/consensi/calorie\"").doesNotContain("action=\"/consensi/sonno\"")
                .contains("Permessi del telefono")
                .contains("Dati di salute (art. 9 GDPR)")
                .contains("Versione 1.22 · accettata il 17/10/2026")
                .contains("href=\"/privacy\"");
        assertThat(html.split("data-consent-switch", -1)).as("tre interruttori veri, per le tre righe che si comandano")
                .hasSize(4);
    }

    @Test
    @DisplayName("con la novità del battito, la frase in cima e nessun «Fatto» da toccare; senza, niente")
    void theNewsIsSaidAtTheTop() {
        String withNews = page(Set.of("main"), model -> model.setVariable("phoneReadsNews", true));
        assertThat(withNews).contains("c&#39;è la riga «Battito a riposo e HRV»").doesNotContain("consensi/novita");
        String without = page(Set.of("main"), model -> { });
        assertThat(without).doesNotContain("consensi/novita").doesNotContain("Battito a riposo e HRV»");
    }

    /**
     * L'interruttore di una lettura mai concessa si tocca come gli altri (25/10, Luca: <i>«L'interruttore deve essere sempre
     * attivabile e disattivabile. Se uno lo sta attivando per la prima volta, gli mostri il pop-up»</i>), e il pop-up chiede
     * quella lettura sola (<i>«Ogni interruttore deve chiedere permesso solo di quello che riguarda se stesso»</i>). Con lo
     * script il tocco lo apre sulla pagina; senza, l'indirizzo lo fa disegnare aperto dal server. Quello che aspetta i passi
     * resta fermo: si accende riaccendendo i passi.
     */
    @Test
    @DisplayName("una lettura mai concessa: l'interruttore apre il suo pop-up, che chiede solo lei")
    void aNeverGivenSwitchAsksForItsOwnConsent() {
        String html = page(Set.of("main"), model -> { });
        String sleep = html.substring(html.indexOf("id=\"consenso-sonno\""));
        sleep = sleep.substring(0, sleep.indexOf("</li>"));
        assertThat(sleep).containsPattern("<a class=\"consent-switch\"\\s+role=\"switch\"\\s+aria-checked=\"false\"\\s+"
                + "href=\"/consensi\\?consenso=sonno#consenso-chiedi-sonno\"\\s+data-consent-first\\s+"
                + "data-consent-dialog=\"consenso-chiedi-sonno\"\\s+aria-label=\"Sonno\"").doesNotContain("is-locked");
        String energy = html.substring(html.indexOf("id=\"consenso-calorie\""));
        energy = energy.substring(0, energy.indexOf("</li>"));
        assertThat(energy).as("aspetta i passi: fermo").contains("<span class=\"consent-switch is-locked\"")
                .doesNotContain("data-consent-first");

        String dialog = html.substring(html.indexOf("id=\"consenso-chiedi-sonno\""));
        dialog = dialog.substring(0, dialog.indexOf("</dialog>"));
        assertThat(dialog).as("anche qui l'informativa").contains("href=\"/privacy-policy\"");
        assertThat(dialog).contains("quanto hai dormito").doesNotContain("passi").doesNotContain("allenamenti")
                .contains("action=\"/consensi/sonno/consenso\"").contains("data-consent-first-cancel")
                .as("chiuso finché non lo si tocca").doesNotContain("open=");
        String phone = html.substring(html.indexOf("id=\"consensi-telefono\""));
        phone = phone.substring(0, phone.indexOf("</section>"));
        assertThat(phone).as("in «Dal telefono» un pop-up solo, per l'unica lettura mai concessa")
                .containsOnlyOnce("class=\"confirm-dialog\"").doesNotContain("id=\"consenso-chiedi-passi\"");
        // Che la frase vada a capo lo chiede alla cascata app.myono.view.TheConsentRowSaysItWholeTest.
    }

    @Test
    @DisplayName("senza script il pop-up arriva aperto dal server; quello delle calorie chiede anche i passi, se mancano")
    void theServerOpensTheAskedOne() {
        List<ConsentRow> nothingYet = List.of(new ConsentRow(PhoneRead.STEPS, ConsentRow.State.NOT_GIVEN, null),
                new ConsentRow(PhoneRead.ENERGY, ConsentRow.State.NOT_GIVEN, null),
                new ConsentRow(PhoneRead.LOCATION, ConsentRow.State.ON, null));
        String html = page(Set.of("main"), model -> {
            model.setVariable("rows", nothingYet);
            model.setVariable("stepsNotGiven", true);
            model.setVariable("asking", "calorie");
        });
        String energy = html.substring(html.indexOf("id=\"consenso-chiedi-calorie\""));
        energy = energy.substring(0, energy.indexOf("</dialog>"));
        assertThat(energy).contains("open=\"open\"").contains("i tuoi passi giornalieri").contains("calorie attive e a riposo");
        String steps = html.substring(html.indexOf("id=\"consenso-chiedi-passi\""));
        steps = steps.substring(0, steps.indexOf("</dialog>"));
        assertThat(steps).doesNotContain("open=").doesNotContain("calorie");
    }

    @Test
    @DisplayName("la carta da sola, come la riceve htmx, con «Spento ora ✓» sulla riga toccata")
    void theCardAloneSaysWhatChanged() {
        String card = page(Set.of("#consensi-telefono"), model -> model.setVariable("changed", PhoneRead.STEPS));
        assertThat(card).startsWith("<section id=\"consensi-telefono\"").contains("Spento ora ✓")
                .doesNotContain("Il tuo account");
    }

    @Test
    @DisplayName("il controller: una parola che non è una lettura è 404, un acceso che non è vero o falso è 400")
    void theControllerSwitchesOnlyWhatItKnows() {
        var consents = mock(HealthConsentService.class);
        var current = mock(CurrentUserProvider.class);
        UUID athlete = UUID.randomUUID();
        when(current.get()).thenReturn(new CurrentUser(athlete, "a@example.com", "A", app.myono.model.Role.USER));
        var controller = new ConsentsController(consents, mock(UserService.class), current, mock(app.myono.service.LabService.class));

        assertThatThrownBy(() -> controller.switchTo("pressione", "false", new MockHttpServletRequest(),
                new ExtendedModelMap(), new RedirectAttributesModelMap())).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> controller.switchTo("passi", "forse", new MockHttpServletRequest(),
                new ExtendedModelMap(), new RedirectAttributesModelMap())).isInstanceOf(ResponseStatusException.class);
        verify(consents, never()).switchTo(any(), any(), anyBoolean(), any());

        var redirect = new RedirectAttributesModelMap();
        assertThat(controller.switchTo("calorie", "false", new MockHttpServletRequest(), new ExtendedModelMap(), redirect))
                .as("senza script si torna alla pagina").isEqualTo("redirect:/consensi");
        verify(consents).switchTo(eq(athlete), eq(PhoneRead.ENERGY), eq(false), any());
        assertThat(redirect.getFlashAttributes().get("changed")).isEqualTo(PhoneRead.ENERGY);

        var htmx = new MockHttpServletRequest();
        htmx.addHeader("HX-Request", "true");
        assertThat(controller.switchTo("gps", "true", htmx, new ExtendedModelMap(), new RedirectAttributesModelMap()))
                .as("con lo script la carta, mai un redirect").isEqualTo("user/consents :: phone");
        verify(consents).switchTo(eq(athlete), eq(PhoneRead.LOCATION), eq(true), any());
    }

    /**
     * Le stesse righe nel passo «Sincronizza» dell'ingresso (29/11, Luca: «se schiaccio salute, esce dall'onboarding e mi porta
     * direttamente all'home page»): ogni interruttore e ogni pop-up mandano sotto /welcome/sync, che il cancello dell'ingresso
     * fa passare, e fuori dall'ingresso restano quelli di «I tuoi consensi».
     */
    @Test
    @DisplayName("dentro all'ingresso gli interruttori e i pop-up mandano sotto /welcome/sync")
    void insideTheSetupTheSwitchesComeBackToIt() {
        String html = page(Set.of("#consensi-telefono"), model -> model.setVariable("consentsBack", "welcome"));
        // Sotto /welcome/sync: con l'ingresso aperto il cancello fa passare solo /welcome (revisione del 29/11).
        assertThat(html).contains("action=\"/welcome/sync/lettura/passi\"").contains("hx-post=\"/welcome/sync/lettura/passi\"")
                .as("il pop-up della lettura mai concessa").contains("action=\"/welcome/sync/consenso/sonno\"")
                .contains("href=\"/welcome/sync?consenso=sonno#consenso-chiedi-sonno\"")
                .doesNotContain("action=\"/consensi/").doesNotContain("href=\"/consensi?consenso=");
        assertThat(page(Set.of("#consensi-telefono"), model -> { })).as("fuori dall'ingresso com'era")
                .contains("action=\"/consensi/passi\"").contains("action=\"/consensi/sonno/consenso\"")
                .doesNotContain("/welcome/sync");

    }

    /**
     * Gli interruttori si aprono da Sincronizzazioni e basta (Luca, 23/10: «Gli switch solo su sincronizzazioni non da i
     * tuoi dati»): «I tuoi dati» non ha la riga, e Indietro torna sempre alla carta Salute.
     */
    @Test
    @DisplayName("la pagina si apre solo da Sincronizzazioni, e Indietro torna lì")
    void itOpensOnlyFromSync() {
        assertThat(render("user/privacy", Set.of("main"), model -> {
            model.setVariable("privacyEmail", "privacy@example.com");
            model.setVariable("plan", app.myono.model.PlanInForce.FREE);
        })).as("«I tuoi dati» non porta agli interruttori").doesNotContain("/consensi").doesNotContain("I tuoi consensi");
        assertThat(render("connections/index", Set.of("main"), model -> {
            model.setVariable("healthEnabled", true);
            model.setVariable("nativeApp", false);
            model.setVariable("healthConsent", app.myono.repository.HealthConsentRepository.State.NONE);
            model.setVariable("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome"), Locale.ITALIAN));
        })).contains("href=\"/consensi\"").contains("Gestisci i tuoi consensi");
    }

    /** La pagina resa con i messaggi veri, in italiano; la usa anche {@link TheLabPagesRenderTest}. */
    /**
     * Analisi e referti come le letture del telefono (29/11, Luca: <i>«nella sezione i miei consensi ci devono essere solo i
     * switch per togliere il consenso [...] nei tuoi consensi non ci deve essere nessun secchiello»</i>): un interruttore
     * ciascuno, acceso o spento con un modulo vero; mai concesso, il tocco apre il pop-up con il testo della casella del
     * foglio; e nessun comando che cancella.
     */
    @Test
    @DisplayName("analisi e referti: un interruttore ciascuno, il pop-up del primo consenso, e niente secchiello")
    void theReportsHaveTheirSwitch() {
        String on = row(page(Set.of("main"), model -> model.setVariable("reportConsent",
                new app.myono.repository.MedicalReportRepository.Consent(GIVEN, null))), "referti");
        assertThat(on).contains(">Referti<").contains("Concesso il 17/10/2026")
                .containsPattern("action=\"/referti/coach\"[\\s\\S]*?name=\"acceso\" value=\"false\"[\\s\\S]*?aria-checked=\"true\"");

        String off = row(page(Set.of("main"), model -> model.setVariable("reportConsent",
                new app.myono.repository.MedicalReportRepository.Consent(GIVEN, OFF))), "referti");
        assertThat(off).contains("Spento il 22/10/2026")
                .containsPattern("action=\"/referti/coach\"[\\s\\S]*?name=\"acceso\" value=\"true\"[\\s\\S]*?aria-checked=\"false\"");

        String changed = row(page(Set.of("main"), model -> {
            model.setVariable("reportConsent", new app.myono.repository.MedicalReportRepository.Consent(GIVEN, OFF));
            model.setVariable("reportCoachChanged", true);
        }), "referti");
        assertThat(changed).contains("consent-now").contains("Spento ora");

        String page = page(Set.of("main"), model -> { });
        assertThat(row(page, "referti")).as("mai concesso: si tocca come le letture del telefono, e apre il suo pop-up")
                .contains("Non ancora concesso: tocca per accenderlo")
                .containsPattern("<a class=\"consent-switch\"\\s+role=\"switch\"\\s+aria-checked=\"false\"\\s+"
                        + "href=\"/consensi\\?consenso=referti#consenso-chiedi-referti\"\\s+data-consent-first\\s+"
                        + "data-consent-dialog=\"consenso-chiedi-referti\"")
                .doesNotContain("is-locked").doesNotContain("action=\"/referti/coach\"");
        String dialog = section(page).substring(section(page).indexOf("id=\"consenso-chiedi-referti\""));
        dialog = dialog.substring(0, dialog.indexOf("</dialog>"));
        assertThat(dialog).as("il testo della casella del foglio dei referti")
                .contains("Accetto che Myono legga i miei referti medici")
                .contains("action=\"/referti/consenso\"").contains("data-consent-first-cancel").doesNotContain("open=")
                .as("e l'informativa, per sapere cosa si accende").contains("href=\"/privacy-policy\"").contains("Leggi l’informativa");
        assertThat(section(page(Set.of("main"), model -> model.setVariable("asking", "referti"))))
                .containsPattern("id=\"consenso-chiedi-referti\"\\s+open=\"open\"");
        assertThat(section(page(Set.of("main"), model -> model.setVariable("reportConsent",
                new app.myono.repository.MedicalReportRepository.Consent(GIVEN, null)))))
                .as("con il consenso dato non c'è il pop-up").doesNotContain("consenso-chiedi-referti");

        String both = section(page(Set.of("main"), model -> {
            model.setVariable("reportConsent", new app.myono.repository.MedicalReportRepository.Consent(GIVEN, null));
            model.setVariable("labConsent", new app.myono.repository.LabRepository.Consent(GIVEN, null));
        }));
        assertThat(both).as("nessun secchiello: si cancella dalle pagine dei dati, o tutto con «Azzera i miei dati»")
                .doesNotContain("/ritira").doesNotContain("icon-trash").doesNotContain("data-confirm=")
                .contains("Analisi e referti").contains("quelli salvati restano, e li elimini dalle loro pagine");
        assertThat(both.split("class=\"record-tile body-row consent-row\"", -1)).as("due righe, due interruttori").hasSize(3);
    }

    /**
     * The research consent (25/12): off until switched on, the never-given switch opens its pop-up like the others, the
     * given one is a real form that switches it off; the home's answer goes back to the home.
     */
    @Test
    @DisplayName("il consenso alle analisi: in «I tuoi consensi» la riga: spenta apre il pop-up, accesa è un modulo che spegne")
    void theConsentsPageHasTheSwitch() {
        String never = researchPage(null, null);
        String row = researchRow(never);
        assertThat(row).contains("Aiuta a migliorare i piani").contains("Non ancora concesso: tocca per accenderlo")
                .containsPattern("<a class=\"consent-switch\"\\s+role=\"switch\"\\s+aria-checked=\"false\"\\s+"
                        + "href=\"/consensi\\?consenso=ricerca#consenso-chiedi-ricerca\"\\s+data-consent-first\\s+"
                        + "data-consent-dialog=\"consenso-chiedi-ricerca\"");
        String dialog = never.substring(never.indexOf("id=\"consenso-chiedi-ricerca\""));
        dialog = dialog.substring(0, dialog.indexOf("</dialog>"));
        assertThat(dialog).contains("action=\"/consensi/ricerca\"").contains("name=\"acceso\" value=\"true\"")
                .contains("href=\"/privacy-policy\"").contains("data-consent-first-cancel").doesNotContain("open=");
        assertThat(researchSection(never)).contains("Il coach continua a parlare solo di te");

        String on = researchPage(RESEARCH_GIVEN, RESEARCH_GIVEN);
        assertThat(researchRow(on)).contains("Concesso il 25/12/2026")
                .containsPattern("action=\"/consensi/ricerca\"[\\s\\S]*?name=\"acceso\" value=\"false\"[\\s\\S]*?aria-checked=\"true\"");
        assertThat(researchSection(on)).as("acceso, niente pop-up").doesNotContain("consenso-chiedi-ricerca");

        assertThat(researchRow(researchPage(null, RESEARCH_GIVEN))).as("detto no").contains("Spento il 25/12/2026").contains("data-consent-first");
    }

    @Test
    @DisplayName("il controller: sì e no si scrivono, dalla Home si torna alla Home, un acceso che non è vero o falso è 400")
    void theControllerWritesTheAnswer() {
        var users = mock(UserService.class);
        var current = mock(CurrentUserProvider.class);
        UUID athlete = UUID.randomUUID();
        when(current.get()).thenReturn(new CurrentUser(athlete, "a@example.com", "A", app.myono.model.Role.USER));
        var controller = new ConsentsController(mock(HealthConsentService.class), users, current, mock(app.myono.service.LabService.class));

        assertThatThrownBy(() -> controller.research("forse", null, new RedirectAttributesModelMap()))
                .isInstanceOf(ResponseStatusException.class);
        verify(users, never()).answerResearch(any(), anyBoolean());

        assertThat(controller.research("true", "home", new RedirectAttributesModelMap())).isEqualTo("redirect:/dashboard");
        verify(users).answerResearch(athlete, true);
        var redirect = new RedirectAttributesModelMap();
        assertThat(controller.research("false", null, redirect)).isEqualTo("redirect:/consensi#consensi-ricerca");
        verify(users).answerResearch(athlete, false);
        assertThat(redirect.getFlashAttributes().get("researchChanged")).isEqualTo(Boolean.TRUE);
        assertThat(controller.research("false", "altrove", new RedirectAttributesModelMap()))
                .as("un'origine sconosciuta torna ai consensi").isEqualTo("redirect:/consensi#consensi-ricerca");
    }

    private static String researchPage(Instant consentAt, Instant answeredAt) {
        return render("user/consents", Set.of("main"), model -> {
            model.setVariable("rows", List.of());
            model.setVariable("back", "/connections#salute");
            model.setVariable("account", new UserService.AccountConsent(GIVEN, "1.47", consentAt, answeredAt));
            model.setVariable("policyVersion", "1.47");
            model.setVariable("nativeApp", false);
            model.setVariable("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome"), Locale.ITALIAN));
        });
    }

    private static String researchSection(String html) {
        String section = html.substring(html.indexOf("id=\"consensi-ricerca\""));
        return section.substring(0, section.indexOf("</section>"));
    }

    private static String researchRow(String html) {
        String row = html.substring(html.indexOf("id=\"consenso-ricerca\""));
        return row.substring(0, row.indexOf("</li>"));
    }

    private static String section(String html) {
        String section = html.substring(html.indexOf("id=\"consensi-analisi-referti\""));
        return section.substring(0, section.indexOf("</section>"));
    }

    private static String row(String html, String slug) {
        String row = html.substring(html.indexOf("id=\"consenso-" + slug + "\""));
        return row.substring(0, row.indexOf("</li>"));
    }

    static String render(String template, Set<String> selectors, Consumer<WebContext> model) {
        ClassLoaderTemplateResolver templates = new ClassLoaderTemplateResolver();
        templates.setPrefix("templates/");
        templates.setSuffix(".html");
        templates.setTemplateMode(TemplateMode.HTML);
        templates.setCharacterEncoding("UTF-8");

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
        IWebExchange exchange = JakartaServletWebApplication.buildApplication(servletContext)
                .buildExchange(new MockHttpServletRequest(servletContext), new MockHttpServletResponse());

        WebContext context = new WebContext(exchange, Locale.ITALIAN);
        context.setVariable(ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                new ThymeleafEvaluationContext(spring, null));
        model.accept(context);
        return ((TemplateEngine) engine).process(template, selectors, context).strip();
    }
}
