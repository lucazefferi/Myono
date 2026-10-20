package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.context.support.GenericWebApplicationContext;
import org.springframework.web.servlet.View;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.messageresolver.SpringMessageResolver;
import org.thymeleaf.spring6.view.ThymeleafViewResolver;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import app.hybrx.controller.CurrentAthlete;
import app.hybrx.controller.DashboardController;
import app.hybrx.controller.NutritionCardModel;
import app.hybrx.dto.ActivitySummary;
import app.hybrx.dto.AthleteEventView;
import app.hybrx.dto.AthleteNow;
import app.hybrx.dto.DailyEnergy;
import app.hybrx.dto.DashboardSummary;
import app.hybrx.dto.HealthStepsView;
import app.hybrx.dto.MacroTargetForm;
import app.hybrx.dto.NextWorkout;
import app.hybrx.dto.NutritionDay;
import app.hybrx.dto.ResultPrompt;
import app.hybrx.dto.RunningWorkout;
import app.hybrx.dto.WeekAtAGlance;
import app.hybrx.model.AthleteEvent;
import app.hybrx.model.AthleteGoal;
import app.hybrx.model.EventKind;
import app.hybrx.model.Role;
import app.hybrx.model.SportType;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.AthleteEventService;
import app.hybrx.service.DailyCheckInService;
import app.hybrx.service.DailyEnergyService;
import app.hybrx.service.DashboardCommentService;
import app.hybrx.service.DashboardService;
import app.hybrx.service.HealthConsentService;
import app.hybrx.service.HealthSleepService;
import app.hybrx.service.HealthStepsService;
import app.hybrx.service.HeavyLegs;
import app.hybrx.service.LastSessionsService;
import app.hybrx.service.MacroCycleService;
import app.hybrx.service.MemoryService;
import app.hybrx.service.NextWorkoutService;
import app.hybrx.service.NutritionService;
import app.hybrx.service.PlannedSessionService;
import app.hybrx.service.RacesWaitingForAResult;
import app.hybrx.service.TrainingPlanService;
import app.hybrx.service.UserService;
import app.hybrx.service.WeightLogService;
import app.hybrx.service.WorkoutSessionService;

/**
 * <b>La home si rende tutta</b>, dal controller vero fino alle date segnate in fondo.
 *
 * <p>Nessuna prova lo faceva: ogni prova della home rendeva un frammento, o leggeva il sorgente, e
 * {@code TheHomeCountsItsQueriesIT} controllava soltanto lo stato 200 — che è proprio lo stato con cui
 * arriva una pagina che Thymeleaf ha fermato a metà (un {@code #{...}} dentro a un altro, un
 * frammento con parametri dentro al {@code <main>}, un metodo su un null). Con il ridisegno del
 * 26/09 (mock 01) la pagina include due frammenti nuovi e ne sposta sei, quindi questa è la prova
 * che serviva prima di cominciare.
 *
 * <p>Il controller vero con i servizi finti, come {@code TheHomeBannersAreLitTest}, e la vista
 * risolta da {@link ThymeleafViewResolver} come fa il DispatcherServlet: senza il
 * {@code RequestContext} di Spring il foglio del check-up ({@code th:field}) non si rende, e la
 * tentazione sarebbe togliere il foglio dalla prova. Solo {@code <main>}: il telaio chiede
 * {@code #authorization}, e non è la pagina che si sta guardando.
 */
class TheHomeRendersWholeTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate SATURDAY = LocalDate.of(2026, 9, 26);

    private final CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
    private final CurrentAthlete athlete = mock(CurrentAthlete.class);
    private final DashboardService dashboard = mock(DashboardService.class);
    private final PlannedSessionService planned = mock(PlannedSessionService.class);
    private final DailyEnergyService dailyEnergy = mock(DailyEnergyService.class);
    private final HealthStepsService steps = mock(HealthStepsService.class);
    private final WorkoutSessionService workouts = mock(WorkoutSessionService.class);
    private final AthleteEventService events = mock(AthleteEventService.class);
    private final RacesWaitingForAResult waiting = mock(RacesWaitingForAResult.class);
    private final NextWorkoutService nextWorkout = mock(NextWorkoutService.class);
    private final UserService users = mock(UserService.class);
    private final NutritionService nutrition = mock(NutritionService.class);
    private final DashboardCommentService comments = mock(DashboardCommentService.class);
    private final app.hybrx.service.DietPlanStore dietPlans = mock(app.hybrx.service.DietPlanStore.class);

    private final AthleteNow now = new AthleteNow(ZoneId.of("Europe/Rome"), SATURDAY, LocalTime.of(21, 30));

    private DashboardController controller;

    @BeforeEach
    void anAthleteWhoHasJustSignedUp() {
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "a@example.com", "Giulia", Role.USER));
        when(athlete.now()).thenReturn(now);
        when(athlete.profile()).thenReturn(Optional.empty());
        when(dashboard.summaryFor(ATHLETE)).thenReturn(new DashboardSummary(0, null, List.of(),
                List.of(), List.of(), DashboardSummary.PlannedWeek.none()));
        when(dailyEnergy.today(any(), any())).thenReturn(new DailyEnergy(0, false));
        when(nextWorkout.forAthlete(any(), any())).thenReturn(new NextWorkout(List.of(), false, null, false));
        LocalDate monday = SATURDAY.minusDays(5);
        when(planned.weeksAround(any(), anyInt(), anyInt())).thenReturn(List.of(new WeekAtAGlance(
                java.util.stream.IntStream.range(0, 7)
                        .mapToObj(day -> new WeekAtAGlance.Day(monday.plusDays(day), List.of(),
                                WeekAtAGlance.State.AHEAD))
                        .toList(), null)));
        when(users.getGoals(ATHLETE)).thenReturn(List.of(AthleteGoal.MARATHON));
        when(users.getMacroTargets(ATHLETE)).thenReturn(new MacroTargetForm(null, null, null, null));

        NutritionDay.Targets targets = new NutritionDay.Targets(2200, 280, 130, 70, false, false);
        when(nutrition.today(ATHLETE)).thenReturn(new NutritionDay(SATURDAY, List.of(), targets));
        when(nutrition.estimatedTargets(ATHLETE)).thenReturn(targets);
        when(nutrition.recentDays(ATHLETE)).thenReturn(List.of());

        controller = new DashboardController(dashboard, mock(MemoryService.class),
                new NutritionCardModel(nutrition, users, dailyEnergy, athlete, comments, dietPlans), nextWorkout, planned,
                dailyEnergy, steps, mock(HealthConsentService.class), mock(HealthSleepService.class),
                mock(DailyCheckInService.class), mock(LastSessionsService.class),
                comments, mock(WeightLogService.class), users,
                mock(TrainingPlanService.class), workouts,
                currentUser, athlete, waiting, events, mock(MacroCycleService.class),
                mock(HeavyLegs.class), mock(app.hybrx.service.PainFollowUp.class),
                mock(app.hybrx.service.SchedulePlanService.class));
    }

    @Test
    @DisplayName("chi si è appena registrato: la pagina arriva in fondo, nell'ordine del mock")
    void aNewAthleteGetsTheWholePage() throws Exception {
        String main = home();

        assertThat(main)
                .as("fino alle date segnate: una pagina fermata a meta' risponde 200 lo stesso")
                .contains("id=\"date-segnate\"")
                .endsWith("</main>");
        assertThat(main).as("nessuna chiave senza testo").doesNotContain("??");
        assertThat(main.split("<h1", -1).length - 1).as("un titolo solo").isEqualTo(1);
        assertInOrder(main,
                "class=\"page-top page-top-hero\"",      // la data e il saluto
                "id=\"load\"",             // l'anello, con il check-up e il coach
                "dashboard-empty",         // le tre vie per cominciare
                // «Oggi» non c'e' per chi non ha una gara da chiudere: il check-up e' una carta di «In programma» (08/10)
                "id=\"next\"",             // la settimana
                "id=\"date-segnate\"");    // e sotto le sue colonne le date segnate
        // La data c'e', ed e' quella dell'atleta: un ordine controllato con indexOf e' vero anche
        // quando uno dei due manca (-1), e la riga della data e' sparita senza che niente andasse
        // rosso (verifiche del 26/09).
        String date = now.readable(org.springframework.context.i18n.LocaleContextHolder.getLocale());
        assertThat(main)
                .as("la data di oggi in cima, la stessa che entra nei prompt del coach")
                .contains("<p class=\"greet-today\">" + date + "</p>");
        assertThat(main.indexOf("page-title"))
                .as("la data e' l'occhiello, il saluto il titolo")
                .isGreaterThan(main.indexOf("greet-today"));

        String hero = main.substring(main.indexOf("id=\"load\""), main.indexOf("</section>", main.indexOf("id=\"load\"")));
        // SUBITO sotto la parola dello stato, cioe' prima della lettura del coach: «dopo» e basta
        // era vero anche con la porta in fondo all'anello, sotto la frase del coach.
        assertThat(hero).contains("readiness-note");
        assertInOrder(hero, "readiness-state", "data-checkin-open", "readiness-note");
        assertThat(count(main, "data-checkin-dialog"))
                .as("il foglio e' uno, anche se le porte sono due")
                .isEqualTo(1);
        assertThat(count(main, "data-checkin-open"))
                .as("la pastiglia sotto lo stato e la carta di «In programma» (08/10: era una riga in «Oggi»)")
                .isEqualTo(2);
        assertThat(count(main, "<a class=\"checkin-state\" href=\"/check-up?compila=true\" data-checkin-open")
                + count(main, "<a class=\"card next-planned week-plan checkup-card\" href=\"/check-up?compila=true\" data-checkin-open"))
                .as("e tutte e due sono collegamenti veri alla pagina con il foglio aperto: senza script "
                        + "un bottone che apre un <dialog> non apre niente")
                .isEqualTo(2);
        assertThat(count(main, "id=\"daily-check-in\"")).isEqualTo(1);
    }

    @Test
    @DisplayName("chi si allena: il timer dentro l'anello, i numeri subito dopo, la gara di oggi una volta sola, le date sotto la settimana")
    void theRaceOfTodayIsNamedOnce() throws Exception {
        AthleteEventView today = event(SATURDAY, "Mezza di Verona");
        // Corsa stamattina e gia' raccontata: finita, e fra quelle che aspettano un risultato non
        // c'e'. Non e' piu' "la prossima" (verifiche del 26/09: scritto il tempo, tornava li').
        AthleteEvent sprint = new AthleteEvent(ATHLETE, SATURDAY, EventKind.RACE, "Sprint del mattino",
                null, SportType.RUNNING);
        sprint.planTiming(LocalTime.of(8, 0), (short) 60);
        AthleteEventView morning = AthleteEventView.of(sprint, SATURDAY);
        AthleteEventView soon = event(SATURDAY.plusDays(10), "10k Milano");
        AthleteEventView later = event(SATURDAY.plusDays(40), "Maratona di Firenze");
        when(events.forTheDashboard(ATHLETE)).thenReturn(List.of(morning, today, soon, later));
        when(waiting.waitingFor(any(), any())).thenReturn(List.of(new ResultPrompt(today.id(), today.title())));
        when(steps.latest(ATHLETE)).thenReturn(Optional.of(new HealthStepsView("HEALTH_CONNECT",
                SATURDAY, "Europe/Rome", 8432)));
        when(workouts.inProgress(ATHLETE)).thenReturn(Optional.of(
                new RunningWorkout(UUID.randomUUID(), "Forza B", Instant.parse("2026-09-26T19:05:00Z"), true)));

        String main = home();

        assertThat(main).contains("id=\"date-segnate\"").endsWith("</main>").doesNotContain("??");
        assertInOrder(main,
                "id=\"load\"",             // l'anello
                "id=\"numeri\"",           // e i numeri, che dall'anello non si staccano
                "id=\"oggi\"",
                "id=\"next\"",
                "id=\"date-segnate\"");

        // L'allenamento in corso SUBITO sotto l'anello, come ha chiesto Davide: dentro alla carta
        // dell'anello, fra l'anello con le sue parole e la lettura del coach. Dopo la carta intera
        // finiva sotto il coach, fuori dal primo schermo.
        int load = main.indexOf("id=\"load\"");
        String hero = main.substring(load, main.indexOf("</section>", load));
        assertThat(hero).contains("running-workout");
        assertInOrder(hero, "gauge-hero", "readiness-state", "running-workout", "readiness-note");

        int from = main.indexOf("id=\"oggi\"");
        String oggi = main.substring(from, main.indexOf("</section>", from));
        assertThat(count(oggi, "Mezza di Verona"))
                .as("la sera della gara: «Com'e' andata?», una volta")
                .isEqualTo(1);
        assertThat(oggi)
                .contains("/programma?risultato=" + today.id())
                .as("e le date non stanno in «Oggi»")
                .doesNotContain("event-row");

        int dates = main.indexOf("id=\"date-segnate\"");
        // Fino alla fine della carta «Programma»: dal 30/09 le carte di oggi stanno sopra di lei, non sotto.
        String under = main.substring(dates);
        assertThat(under)
                .as("sotto la settimana la prossima e' quella dopo, e la terza sta dietro a «+ un'altra»")
                .contains("10k Milano")
                .contains("+ un&#39;altra")
                .contains("Maratona di Firenze")
                .as("non la gara che «Com'e' andata?» sta gia' chiedendo")
                .doesNotContain("Mezza di Verona")
                .as("e non quella finita stamattina, gia' raccontata")
                .doesNotContain("Sprint del mattino");
    }

    /**
     * <b>E chi ha gia' degli allenamenti.</b> Le due prove qui sopra danno un riepilogo vuoto, quindi
     * la meta' della pagina che dipende da {@code summary.hasData()} - i sette giorni, le caselle
     * della settimana e delle calorie - non si rendeva mai qui; la copre anche la IT, che pero'
     * chiede il database.
     */
    @Test
    @DisplayName("chi si allena da un po': i sette giorni, aperti, e le caselle dei numeri si rendono fino in fondo")
    void anAthleteWithHistoryGetsTheWholePage() throws Exception {
        ActivitySummary run = new ActivitySummary(UUID.randomUUID(), Instant.parse("2026-09-25T06:30:00Z"),
                SportType.RUNNING.id(), null, 2352, 6000.0, 392.0, 161, 174, null, null, null, null,
                "STRAVA", null, null, null, null);
        List<DashboardSummary.DayPoint> week = java.util.stream.IntStream.range(0, 7)
                .mapToObj(day -> new DashboardSummary.DayPoint(SATURDAY.minusDays(6 - day), 0, List.of()))
                .toList();
        when(dashboard.summaryFor(ATHLETE)).thenReturn(new DashboardSummary(120, 1.0, List.of(),
                List.of(run), week, DashboardSummary.PlannedWeek.none()));

        String main = home();

        assertThat(main).endsWith("</main>").doesNotContain("??").doesNotContain("dashboard-empty");
        assertInOrder(main, "id=\"load\"", "id=\"numeri\"", "id=\"next\"", "id=\"days\"");
        int numbers = main.indexOf("id=\"numeri\"");
        assertThat(main.substring(numbers, main.indexOf("</section>", numbers)))
                .as("la casella di quanto e' costato l'allenamento, accanto all'anello (28/09)")
                .contains("tile-burn");
        assertThat(main).contains("class=\"day-bars\"");
    }

    private AthleteEventView event(LocalDate day, String title) {
        return AthleteEventView.of(new AthleteEvent(ATHLETE, day, EventKind.RACE, title, null,
                SportType.RUNNING), SATURDAY);
    }

    /**
     * <b>«Attività eliminata.» sulla home</b> (taglio 5, D5, 26/09). «Elimina» sulla carta dell'ultima
     * seduta torna qui ({@code /dashboard#last-session}) con la frase in flash, e la home non disegnava
     * {@code successKey}: l'attività spariva senza una parola. Lo stesso per «Perché l'hai saltato?»,
     * che torna qui con {@code planned.explained}. Sotto la testata, come il check-up salvato.
     *
     * <p>Il giro intero, come il gemello sullo storico (verifica delle prove, 8): l'eliminazione per HTTP
     * con {@code back=/dashboard}, il suo redirect e il suo flash, e la home resa con quel flash - un
     * flash scritto a mano restava verde il giorno che il controller ne metteva un altro.
     */
    @Test
    @DisplayName("eliminata un'attivita' dalla home, la home lo dice, sotto la testata")
    void aDeletionOnTheHomeSaysSo() throws Exception {
        ActivityPages.Server server = new ActivityPages.Server();
        org.springframework.test.web.servlet.MvcResult deleted = server.mvc.perform(
                org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/activities/" + ActivityPages.corsa().id() + "/delete").param("back", "/dashboard"))
                .andReturn();
        assertThat(deleted.getResponse().getRedirectedUrl()).isEqualTo("/dashboard#last-session");
        String main = home(deleted.getFlashMap());

        String said = main.substring(main.indexOf("</header>"), main.indexOf("readiness"));
        assertThat(said).as("sotto la testata, prima dell'anello")
                .containsPattern("<div class=\"alert alert-success\" role=\"status\">Attività eliminata.</div>");
        assertThat(home()).as("e senza niente da dire, niente").doesNotContain("Attività eliminata.");
    }

    /**
     * <b>Senza script, un pasto rifiutato dalla home torna sulla home, dove è stato scritto</b> (taglio 6, 26/09;
     * dal 27/09 con il monitor intero sulla home, e il pasto di nuovo nella piega in fondo alle sue cifre -
     * «Registra un pasto deve rimanere in home col monitor come era prima»). Un rifiuto torna nella piega
     * aperta con le parole scritte e la frase dentro, non su /diet e non in cima al monitor. Il giro intero: il
     * controller vero, il suo redirect e il suo flash, la home resa con quel flash.
     */
    @Test
    @DisplayName("senza script, un pasto rifiutato dalla home torna nella piega del monitor, aperta, con le parole scritte")
    void aRefusedMealFromTheHomeComesBackInItsSheet() throws Exception {
        when(nutrition.isEstimateAvailable()).thenReturn(true);
        when(nutrition.log(eq(ATHLETE), any(), any())).thenReturn(
                app.hybrx.dto.MealLogged.failed("nutrition.error.unreadable"));
        org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap redirect =
                new org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap();

        String view = foodCard().logMeal("un piatto di qualcosa", null, "/dashboard", null,
                new ExtendedModelMap(), redirect, new MockHttpServletResponse());
        assertThat(view).isEqualTo("redirect:/dashboard?pasto=true#pasto");
        String main = home(new java.util.HashMap<String, Object>(redirect.getFlashAttributes()));

        String fold = TemplatePages.element(main, "<details class=\"meal-log\" id=\"pasto\"");
        assertThat(fold.substring(0, fold.indexOf('>'))).as("la piega del pasto, aperta dal server").contains(" open");
        assertThat(fold).as("con la frase dentro, dove si guarda")
                .containsPattern("<p class=\"alert alert-error\"[^>]*data-arrive-here");
        assertThat(fold).contains("value=\"un piatto di qualcosa\"");
        String today = TemplatePages.element(main, "<section class=\"nutrition-today\"");
        assertThat(today.replace(fold, ""))
                .as("e la frase una volta sola: non anche in cima al monitor (sulla home dal 27/09)")
                .isNotEmpty().doesNotContain("alert alert-error");
    }

    /**
     * Niente frase del coach sotto a un pasto appena registrato, dal 02/10: la scriveva il modello a ogni pasto, e
     * Luca l'ha tolta per il costo. Un flash rimasto da prima del deploy non la rimette, e non apre la piega.
     */
    @Test
    @DisplayName("senza script, un pasto registrato non porta nessuna frase del coach, e la piega resta chiusa")
    void aMealBringsNoSentenceOfTheCoach() throws Exception {
        when(nutrition.isEstimateAvailable()).thenReturn(true);

        String main = home(java.util.Map.of("nutritionAdvice", "Buon piatto: tante proteine."));

        String fold = TemplatePages.element(main, "<details class=\"meal-log\" id=\"pasto\"");
        assertThat(fold.substring(0, fold.indexOf('>'))).doesNotContain(" open");
        assertThat(main).doesNotContain("Buon piatto: tante proteine.");
    }

    /** Il controller del cibo, con lo stesso riempitore della home. */
    private app.hybrx.controller.NutritionController foodCard() {
        return new app.hybrx.controller.NutritionController(nutrition, users,
                new NutritionCardModel(nutrition, users, dailyEnergy, athlete, comments, dietPlans), currentUser,
                mock(app.hybrx.controller.PhotoUploadLimit.class), new app.hybrx.controller.PhotoIntake());
    }

    private String home() throws Exception {
        return home(java.util.Map.of());
    }

    /**
     * Il consenso al testo nuovo si chiede sulla home, con il suo testo e il comando che lo dà (Luca, 20/10: «Il consenso
     * nuovo deve essere chiesto con messaggio in home non da connessioni»). Il primo giro era un avviso che mandava a
     * Connessioni.
     */
    @Test
    @DisplayName("nell'app, con il consenso al testo di prima, la home chiede quello nuovo lei stessa")
    void theNewConsentIsAskedOnTheHome() throws Exception {
        String asked = home(java.util.Map.of(), true, true);
        String card = asked.substring(asked.indexOf("data-health-consent-home"));
        card = card.substring(0, card.indexOf("</section>"));

        assertThat(card).as("il testo a cui si acconsente, intero")
                .contains("le calorie attive e a riposo di ogni giorno");
        assertThat(card).as("e il comando che lo dà, dove lo apre il telefono").contains("data-health-consent-yes");
        assertThat(card).doesNotContain("/connections");
        assertThat(asked.indexOf("data-health-consent-home"))
                .as("in cima, prima del saluto").isLessThan(asked.indexOf("page-top-hero"));
        assertThat(count(asked, "data-health-sync-root")).as("una radice sola per lo script").isEqualTo(1);

        assertThat(home(java.util.Map.of(), false, true)).as("nel browser no").doesNotContain("data-health-consent-home");
        assertThat(home(java.util.Map.of(), true, false)).as("con il consenso di oggi no")
                .doesNotContain("data-health-consent-home");
    }

    private String home(java.util.Map<String, Object> flash, boolean insideTheApp, boolean asksAgain) throws Exception {
        ExtendedModelMap model = new ExtendedModelMap();
        model.addAllAttributes(flash);
        String view = controller.dashboard(model, new MockHttpServletRequest(), null);
        model.addAttribute("today", SATURDAY);
        model.addAttribute("when", new AvailableInTheAppTest.Clock(ZoneId.of("Europe/Rome")));
        model.addAttribute("nativeApp", insideTheApp);
        model.addAttribute("healthConsentAsksAgain", asksAgain);
        return renderMain(view, model);
    }

    /** Il controller vero, poi la vista come la risolve il DispatcherServlet: solo {@code <main>}. */
    private String home(java.util.Map<String, Object> flash) throws Exception {
        ExtendedModelMap model = new ExtendedModelMap();
        // Il flash di un redirect: Spring lo mette nel modello prima di chiamare il controller.
        model.addAllAttributes(flash);
        String view = controller.dashboard(model, new MockHttpServletRequest(), null);
        assertThat(view).isEqualTo("dashboard/index");
        // Quello che le advice aggiungono a ogni pagina, e che la home legge.
        model.addAttribute("today", SATURDAY);
        model.addAttribute("when", new AvailableInTheAppTest.Clock(ZoneId.of("Europe/Rome")));
        model.addAttribute("nativeApp", false);
        return renderMain(view, model);
    }

    /**
     * {@code <main>} di una pagina, risolta da {@link ThymeleafViewResolver}.
     *
     * <p>Il resolver e non il motore nudo: è lui che mette nel contesto il {@code RequestContext}, e
     * senza quello {@code th:field} non ha un {@code BindStatus} e il foglio del check-up muore.
     */
    static String renderMain(String view, Map<String, Object> model) throws Exception {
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

        View resolved = views.resolveViewName(view + " :: main", Locale.ITALIAN);
        assertThat(resolved).as(view + ": il nome della vista si risolve").isNotNull();
        MockHttpServletRequest request = new MockHttpServletRequest(servletContext);
        MockHttpServletResponse response = new MockHttpServletResponse();
        resolved.render(model, request, response);
        return response.getContentAsString().strip();
    }

    private static void assertInOrder(String page, String... markers) {
        int previous = -1;
        for (String marker : markers) {
            int at = page.indexOf(marker);
            assertThat(at).as("%s is on the page", marker).isGreaterThan(-1);
            assertThat(at).as("%s comes after everything above it", marker).isGreaterThan(previous);
            previous = at;
        }
    }

    private static int count(String text, String needle) {
        int found = 0;
        for (int at = text.indexOf(needle); at >= 0; at = text.indexOf(needle, at + 1)) {
            found++;
        }
        return found;
    }
}
