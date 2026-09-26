package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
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
import app.hybrx.service.strava.StravaProperties;

/**
 * <b>La home si rende tutta</b>, dal controller vero fino alla riga di Strava in fondo.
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

    private DashboardController controller;

    @BeforeEach
    void anAthleteWhoHasJustSignedUp() {
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "a@example.com", "Giulia", Role.USER));
        AthleteNow now = new AthleteNow(ZoneId.of("Europe/Rome"), SATURDAY, LocalTime.of(21, 30));
        when(athlete.now()).thenReturn(now);
        when(athlete.profile()).thenReturn(Optional.empty());
        when(dashboard.summaryFor(ATHLETE)).thenReturn(new DashboardSummary(0, null, List.of(), null,
                List.of(), List.of(), DashboardSummary.PlannedWeek.none()));
        when(dailyEnergy.today(any(), any(), anyBoolean())).thenReturn(new DailyEnergy(0, false, false));
        when(nextWorkout.forAthlete(any(), any())).thenReturn(new NextWorkout(List.of(), false, null, false));
        LocalDate monday = SATURDAY.minusDays(5);
        when(planned.weeksAround(any(), anyInt(), anyInt())).thenReturn(List.of(new WeekAtAGlance(
                java.util.stream.IntStream.range(0, 7)
                        .mapToObj(day -> new WeekAtAGlance.Day(monday.plusDays(day), List.of(),
                                WeekAtAGlance.State.AHEAD))
                        .toList(), null)));
        when(users.getGoals(ATHLETE)).thenReturn(List.of(AthleteGoal.MARATHON));
        when(users.getMacroTargets(ATHLETE)).thenReturn(new MacroTargetForm(null, null, null, null));

        NutritionService nutrition = mock(NutritionService.class);
        NutritionDay.Targets targets = new NutritionDay.Targets(2200, 280, 130, 70, false, false);
        when(nutrition.today(ATHLETE)).thenReturn(new NutritionDay(SATURDAY, List.of(), targets));
        when(nutrition.estimatedTargets(ATHLETE)).thenReturn(targets);
        when(nutrition.recentDays(ATHLETE)).thenReturn(List.of());

        controller = new DashboardController(dashboard, mock(MemoryService.class),
                new NutritionCardModel(nutrition, users, dailyEnergy, athlete), nextWorkout, planned,
                dailyEnergy, steps, mock(HealthConsentService.class), mock(HealthSleepService.class),
                mock(DailyCheckInService.class), mock(LastSessionsService.class),
                mock(DashboardCommentService.class), mock(WeightLogService.class), users,
                mock(TrainingPlanService.class), workouts,
                new StravaProperties(null, null, null, null, null),
                currentUser, athlete, waiting, events, mock(MacroCycleService.class),
                mock(HeavyLegs.class));
    }

    @Test
    @DisplayName("chi si è appena registrato: la pagina arriva in fondo, nell'ordine del mock")
    void aNewAthleteGetsTheWholePage() throws Exception {
        String main = home();

        assertThat(main)
                .as("fino alla riga di Strava: una pagina fermata a meta' risponde 200 lo stesso")
                .contains("id=\"sync\"")
                .endsWith("</main>");
        assertThat(main).as("nessuna chiave senza testo").doesNotContain("??");
        assertThat(main.split("<h1", -1).length - 1).as("un titolo solo").isEqualTo(1);
        assertInOrder(main,
                "class=\"page-top\"",      // la data e il saluto
                "id=\"load\"",             // l'anello, con il check-up e il coach
                "dashboard-empty",         // le tre vie per cominciare
                "id=\"oggi\"",             // quello che c'e' da fare oggi
                "id=\"next\"",             // la settimana
                "id=\"sync\"");            // e in fondo le righe dei collegamenti
        assertThat(main.indexOf("page-title"))
                .as("la data e' l'occhiello, il saluto il titolo")
                .isGreaterThan(main.indexOf("greet-today"));

        String hero = main.substring(main.indexOf("id=\"load\""), main.indexOf("</section>", main.indexOf("id=\"load\"")));
        assertThat(hero.indexOf("data-checkin-open"))
                .as("la porta del check-up e' subito sotto la parola dello stato, dentro l'anello")
                .isGreaterThan(hero.indexOf("readiness-state"));
        assertThat(count(main, "data-checkin-dialog"))
                .as("il foglio e' uno, anche se le porte sono due")
                .isEqualTo(1);
        assertThat(count(main, "data-checkin-open"))
                .as("la pastiglia sotto lo stato e la riga in «Oggi», come nel mock")
                .isEqualTo(2);
        assertThat(count(main, "id=\"daily-check-in\"")).isEqualTo(1);
    }

    @Test
    @DisplayName("chi si allena: il timer sotto l'anello, i numeri subito dopo, e la gara di oggi una volta sola")
    void theRaceOfTodayIsNamedOnce() throws Exception {
        AthleteEventView today = event(SATURDAY, "Mezza di Verona");
        AthleteEventView soon = event(SATURDAY.plusDays(10), "10k Milano");
        AthleteEventView later = event(SATURDAY.plusDays(40), "Maratona di Firenze");
        when(events.forTheDashboard(ATHLETE)).thenReturn(List.of(today, soon, later));
        when(waiting.waitingFor(any(), any())).thenReturn(List.of(new ResultPrompt(today.id(), today.title())));
        when(steps.latest(ATHLETE)).thenReturn(Optional.of(new HealthStepsView("HEALTH_CONNECT",
                SATURDAY, "Europe/Rome", 8432, Instant.parse("2026-09-26T18:00:00Z"))));
        when(workouts.inProgress(ATHLETE)).thenReturn(Optional.of(
                new RunningWorkout(UUID.randomUUID(), "Forza B", Instant.now().minusSeconds(1500), true)));

        String main = home();

        assertThat(main).contains("id=\"sync\"").doesNotContain("??");
        assertInOrder(main,
                "id=\"load\"",             // l'anello
                "running-workout",         // subito sotto, come ha chiesto Davide
                "id=\"numeri\"",           // e i numeri, che dall'anello non si staccano
                "id=\"oggi\"",
                "id=\"next\"");

        int from = main.indexOf("id=\"oggi\"");
        String oggi = main.substring(from, main.indexOf("</section>", from));
        assertThat(count(oggi, "Mezza di Verona"))
                .as("la sera della gara: «Com'e' andata?», e non anche la stessa gara come prossima")
                .isEqualTo(1);
        assertThat(oggi)
                .contains("/programma?risultato=" + today.id())
                .as("la prossima e' quella dopo, e la terza sta dietro a «+ un'altra»")
                .contains("10k Milano")
                .contains("+ un&#39;altra")
                .contains("Maratona di Firenze");
    }

    private AthleteEventView event(LocalDate day, String title) {
        return AthleteEventView.of(new AthleteEvent(ATHLETE, day, EventKind.RACE, title, null,
                SportType.RUNNING), SATURDAY);
    }

    /** Il controller vero, poi la vista come la risolve il DispatcherServlet: solo {@code <main>}. */
    private String home() throws Exception {
        ExtendedModelMap model = new ExtendedModelMap();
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
