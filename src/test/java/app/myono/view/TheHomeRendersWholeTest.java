package app.myono.view;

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

import app.myono.controller.CurrentAthlete;
import app.myono.controller.DashboardController;
import app.myono.controller.NutritionCardModel;
import app.myono.dto.ActivitySummary;
import app.myono.dto.AthleteEventView;
import app.myono.dto.AthleteNow;
import app.myono.dto.DailyEnergy;
import app.myono.dto.DashboardSummary;
import app.myono.dto.HealthStepsView;
import app.myono.dto.MacroTargetForm;
import app.myono.dto.NextWorkout;
import app.myono.dto.NutritionDay;
import app.myono.dto.ResultPrompt;
import app.myono.dto.RunningWorkout;
import app.myono.dto.WeekAtAGlance;
import app.myono.model.AthleteEvent;
import app.myono.model.AthleteGoal;
import app.myono.model.EventKind;
import app.myono.model.Role;
import app.myono.model.SportType;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteEventService;
import app.myono.service.DailyCheckInService;
import app.myono.service.DailyEnergyService;
import app.myono.service.DashboardCommentService;
import app.myono.service.DashboardService;
import app.myono.service.HealthConsentService;
import app.myono.service.HealthSleepService;
import app.myono.service.HealthStepsService;
import app.myono.service.HeavyLegs;
import app.myono.service.LastSessionsService;
import app.myono.service.MacroCycleService;
import app.myono.service.MemoryService;
import app.myono.service.NextWorkoutService;
import app.myono.service.NutritionService;
import app.myono.service.PlannedSessionService;
import app.myono.service.RacesWaitingForAResult;
import app.myono.service.TrainingPlanService;
import app.myono.service.UserService;
import app.myono.service.WeightLogService;
import app.myono.service.WorkoutSessionService;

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
public class TheHomeRendersWholeTest {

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
    private final app.myono.service.DietPlanStore dietPlans = mock(app.myono.service.DietPlanStore.class);

    private final AthleteNow now = new AthleteNow(ZoneId.of("Europe/Rome"), SATURDAY, LocalTime.of(21, 30));

    private DashboardController controller;

    @BeforeEach
    void anAthleteWhoHasJustSignedUp() {
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "a@example.com", "Giulia", Role.USER));
        when(athlete.now()).thenReturn(now);
        when(athlete.profile()).thenReturn(Optional.empty());
        when(dashboard.summaryFor(ATHLETE)).thenReturn(new DashboardSummary(0, null, List.of(),
                List.of(), List.of(), DashboardSummary.PlannedWeek.none(), app.myono.dto.ConditionToday.none()));
        when(dailyEnergy.today(any(), any())).thenReturn(new DailyEnergy(0, false));
        when(dailyEnergy.yesterday(any(), any())).thenReturn(new DailyEnergy(0, false));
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
        when(nutrition.card(ATHLETE)).thenAnswer(ask -> new app.myono.service.NutritionService.Card(nutrition.today(ATHLETE), targets));
        // La home passa gli obiettivi che ha già letto (15/11): la stessa carta.
        when(nutrition.card(org.mockito.ArgumentMatchers.eq(ATHLETE), org.mockito.ArgumentMatchers.anyList())).thenAnswer(ask -> new app.myono.service.NutritionService.Card(nutrition.today(ATHLETE), targets));
        when(nutrition.recentDays(ATHLETE)).thenReturn(List.of());

        controller = new DashboardController(dashboard, mock(MemoryService.class),
                new NutritionCardModel(nutrition, users, dailyEnergy, athlete, comments, dietPlans,
                        mock(app.myono.service.NutritionTrendService.class)), nextWorkout, planned,
                dailyEnergy, steps, mock(HealthConsentService.class), mock(HealthSleepService.class),
                mock(DailyCheckInService.class), mock(LastSessionsService.class),
                comments, mock(WeightLogService.class), users,
                mock(TrainingPlanService.class), workouts,
                currentUser, athlete, waiting, events, mock(MacroCycleService.class),
                mock(HeavyLegs.class), mock(app.myono.service.PainFollowUp.class),
                mock(app.myono.service.SchedulePlanService.class), org.mockito.Mockito.mock(app.myono.service.WeekAvailabilityService.class), mock(app.myono.service.AdaptedWeekService.class),
                mock(app.myono.service.PlanNudge.class));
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
                "class=\"page-top home-date\"",      // la data e il saluto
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
                .as("la pastiglia sotto lo stato, la carta di «In programma» (08/10: era una riga in «Oggi») e, dal 17/12, "
                        + "«Oggi» di Bento finché il check-up è da fare (dal 20/12 l'avviso «Check-up da fare»)")
                .isEqualTo(3);
        assertThat(count(main, "<a class=\"checkin-state\" href=\"/check-up?compila=true\" data-checkin-open")
                + count(main, "<a class=\"card next-planned week-plan checkup-card\" href=\"/check-up?compila=true\" data-checkin-open")
                + count(main, "<a class=\"checkup-alert\" href=\"/check-up?compila=true\" data-checkin-open"))
                .as("e tutte e tre sono collegamenti veri alla pagina con il foglio aperto: senza script "
                        + "un bottone che apre un <dialog> non apre niente")
                .isEqualTo(3);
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
        AthleteEventView morning = AthleteEventView.of(sprint, SATURDAY);
        AthleteEventView soon = event(SATURDAY.plusDays(10), "10k Milano");
        AthleteEventView later = event(SATURDAY.plusDays(40), "Maratona di Firenze");
        when(events.forTheDashboard(ATHLETE)).thenReturn(List.of(morning, today, soon, later));
        when(waiting.waitingFor(any(), any())).thenReturn(List.of(new ResultPrompt(today.id(), today.title())));
        when(events.overToday(eq(ATHLETE), any())).thenReturn(java.util.Set.of(morning.id()));
        when(steps.forTheHome(eq(ATHLETE), any())).thenReturn(Optional.of(new HealthStepsView("HEALTH_CONNECT",
                SATURDAY, "Europe/Rome", 8432)));
        when(workouts.inProgress(ATHLETE)).thenReturn(Optional.of(
                new RunningWorkout(UUID.randomUUID(), "Forza B", Instant.parse("2026-09-26T19:05:00Z"), true)));

        String main = home();

        assertThat(main).contains("id=\"date-segnate\"").endsWith("</main>").doesNotContain("??");
        assertInOrder(main,
                "id=\"load\"",             // l'anello
                "id=\"numeri\"",           // e i numeri, che dall'anello non si staccano
                "id=\"next\"",
                "result-card",              // «Risultati», dal 06/12 sotto la settimana nel piano (dal 01/11 in «In programma»)
                "id=\"date-segnate\"");

        // L'allenamento in corso SUBITO sotto l'anello, come ha chiesto Davide: dentro alla carta
        // dell'anello, fra l'anello con le sue parole e la lettura del coach. Dopo la carta intera
        // finiva sotto il coach, fuori dal primo schermo.
        int load = main.indexOf("id=\"load\"");
        String hero = main.substring(load, main.indexOf("</section>", load));
        assertThat(hero).contains("running-workout");
        assertInOrder(hero, "gauge-hero", "readiness-state", "running-workout", "readiness-note");

        int from = main.indexOf("result-card");
        // Dal 06/12 la carta «Risultati» sta sotto la settimana, prima delle date segnate.
        String oggi = main.substring(from, main.indexOf("id=\"date-segnate\"", from));
        assertThat(count(oggi, "Mezza di Verona"))
                .as("la sera della gara: la carta «Risultati», una volta")
                .isEqualTo(1);
        assertThat(oggi)
                .contains("/programma?risultato=" + today.id())
                .as("e le date non stanno nella carta")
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
                "WATCH", null, null, null, null);
        List<DashboardSummary.DayPoint> week = java.util.stream.IntStream.range(0, 7)
                .mapToObj(day -> new DashboardSummary.DayPoint(SATURDAY.minusDays(6 - day), 0, List.of()))
                .toList();
        when(dashboard.summaryFor(ATHLETE)).thenReturn(new DashboardSummary(120, 1.0, List.of(),
                List.of(run), week, DashboardSummary.PlannedWeek.none(), app.myono.dto.ConditionToday.none()));

        String main = home();

        assertThat(main).endsWith("</main>").doesNotContain("??").doesNotContain("dashboard-empty");
        assertInOrder(main, "id=\"load\"", "id=\"numeri\"", "id=\"next\"");
        int numbers = main.indexOf("id=\"numeri\"");
        assertThat(main.substring(numbers, main.indexOf("</section>", numbers)))
                .as("«Bruciate oggi» è uscita dalla Home il 30/12").doesNotContain("tile-burn");
        assertThat(main).as("i sette giorni hanno la loro pagina dal 02/11").doesNotContain("class=\"day-bars\"");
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
        // Dal 20/11 la frase è quella del Cestino, con «Ripristina», e la disegna il layout sopra a ogni pagina
        // (TheHistoryRowsTest la guarda resa): qui il flash che la porta, e la home che non ne dice una seconda.
        assertThat((java.util.Map<String, Object>) deleted.getFlashMap()).containsEntry("trashedId", ActivityPages.Server.KEPT);
        assertThat(home(deleted.getFlashMap())).as("una frase sola: quella del layout").doesNotContain("Attività eliminata.");
    }

    /**
     * <b>Senza script, un pasto rifiutato dalla home torna sulla home, dove è stato scritto</b> (taglio 6, 26/09;
     * dal 27/09 con il monitor intero sulla home, e il pasto di nuovo nella piega in fondo alle sue cifre -
     * «Registra un pasto deve rimanere in home col monitor come era prima»; dal 07/12 una casella sempre aperta).
     * Un rifiuto torna nella casella
     * aperta con le parole scritte e la frase dentro, non su /diet e non in cima al monitor. Il giro intero: il
     * controller vero, il suo redirect e il suo flash, la home resa con quel flash.
     */
    @Test
    @DisplayName("senza script, un pasto rifiutato dalla home torna nella casella del monitor, con le parole scritte")
    void aRefusedMealFromTheHomeComesBackInItsSheet() throws Exception {
        when(nutrition.isEstimateAvailable()).thenReturn(true);
        when(nutrition.dayOfMeal(eq(ATHLETE), any(), any())).thenReturn(LocalDate.of(2026, 9, 25));
        when(nutrition.log(eq(ATHLETE), any(), any(), any())).thenReturn(
                app.myono.dto.MealLogged.failed("nutrition.error.unreadable"));
        org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap redirect =
                new org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap();

        String view = foodCard().logMeal("un piatto di qualcosa", null, "/dashboard", null, null, null,
                new ExtendedModelMap(), redirect, new MockHttpServletResponse());
        assertThat(view).isEqualTo("redirect:/dashboard?pasto=true#pasto");
        String main = home(new java.util.HashMap<String, Object>(redirect.getFlashAttributes()));

        String fold = TemplatePages.element(main, "<div class=\"meal-log\" id=\"pasto\"");
        assertThat(fold).as("con la frase dentro, dove si guarda")
                .containsPattern("<p class=\"alert alert-error\"[^>]*data-arrive-here");
        assertThat(TheBodyWeightTakesACommaTest.mealIn(fold)).isEqualTo("un piatto di qualcosa");
        String today = TemplatePages.element(main, "<section class=\"nutrition-today\"");
        assertThat(today.replace(fold, ""))
                .as("e la frase una volta sola: non anche in cima al monitor (sulla home dal 27/09)")
                .isNotEmpty().doesNotContain("alert alert-error");
    }

    /**
     * Niente frase del coach sotto a un pasto appena registrato, dal 02/10: la scriveva il modello a ogni pasto, e
     * Luca l'ha tolta per il costo. Un flash rimasto da prima del deploy non la rimette, e la casella resta vuota.
     */
    @Test
    @DisplayName("senza script, un pasto registrato non porta nessuna frase del coach, e la casella resta vuota")
    void aMealBringsNoSentenceOfTheCoach() throws Exception {
        when(nutrition.isEstimateAvailable()).thenReturn(true);

        String main = home(java.util.Map.of("nutritionAdvice", "Buon piatto: tante proteine."));

        String fold = TemplatePages.element(main, "<div class=\"meal-log\" id=\"pasto\"");
        assertThat(fold).isNotEmpty().doesNotContain("alert-error");
        assertThat(TheBodyWeightTakesACommaTest.mealIn(fold)).isEmpty();
        assertThat(main).doesNotContain("Buon piatto: tante proteine.");
    }

    /** Il controller del cibo, con lo stesso riempitore della home. */
    private app.myono.controller.NutritionController foodCard() {
        return new app.myono.controller.NutritionController(nutrition, users,
                new NutritionCardModel(nutrition, users, dailyEnergy, athlete, comments, dietPlans,
                        mock(app.myono.service.NutritionTrendService.class)), currentUser,
                mock(app.myono.controller.PhotoUploadLimit.class), new app.myono.controller.PhotoIntake(), org.mockito.Mockito.mock(app.myono.service.DashboardService.class), org.mockito.Mockito.mock(app.myono.service.TrashService.class));
    }

    /**
     * The tabs, the cards that scroll under them and the list the address is read against say one order; each card is cut
     * under the tab of its own place (Davide, 01/01: «Home attività recenti editor alimentare calendario feed»).
     */
    @Test
    @DisplayName("i cartigli e le schede della Home stanno nello stesso ordine: Oggi, Allenamenti, Alimentazione, Piano, Feed")
    void theTabsAndThePartsKeepOneOrder() throws Exception {
        String main = home();
        java.util.List<String> tabs = new java.util.ArrayList<>();
        java.util.regex.Matcher tab = java.util.regex.Pattern.compile("class=\"home-tab\\b[^>]*data-tab=\"([a-z]+)\"").matcher(main);
        while (tab.find()) {
            tabs.add(tab.group(1));
        }
        java.util.List<String> slides = new java.util.ArrayList<>();
        java.util.regex.Matcher slide = java.util.regex.Pattern.compile("class=\"home-slide\" data-slide=\"([a-z]+)\"").matcher(main);
        while (slide.find()) {
            slides.add(slide.group(1));
        }
        assertThat(tabs).containsExactly("oggi", "allenamenti", "alimentazione", "piano", "feed");
        assertThat(slides).isEqualTo(tabs);
        assertThat(app.myono.controller.DashboardController.HOME_TABS).isEqualTo(tabs);
        String css = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/css/app.css"));
        for (int i = 0; i < tabs.size(); i++) {
            assertThat(css).contains(".home-slide[data-slide=\"" + tabs.get(i) + "\"] { --slide-i: " + i + "; }");
            if (i > 0) {
                assertThat(css).as("il ritaglio di " + tabs.get(i)).containsPattern("data-slide=\"" + tabs.get(i)
                        + "\"\\] > \\.home-tab-frame > \\.home-tab-cut::before \\{ clip-path: polygon\\([^,]*, [^,]*, calc\\(" + i * 20 + "% - ");
            }
        }
    }

    private String home() throws Exception {
        return home(java.util.Map.of());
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
