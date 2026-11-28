package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import app.myono.controller.DashboardCommentController;
import app.myono.dto.AthleteNow;
import app.myono.dto.BoxAdvice;
import app.myono.dto.CoachTones;
import app.myono.dto.DashboardSummary;
import app.myono.dto.GymCoachReply;
import app.myono.dto.NutritionDay;
import app.myono.model.CoachTone;
import app.myono.model.DashboardBox;
import app.myono.repository.DashboardCommentRepository;
import app.myono.repository.UserGoalRepository;
import app.myono.service.ActivityQueryService;
import app.myono.service.AthleteClock;
import app.myono.service.AthleteEventService;
import app.myono.service.CoachTopicPolicy;
import app.myono.service.DailyEnergyService;
import app.myono.service.DashboardCommentService;
import app.myono.service.DashboardService;
import app.myono.service.HealthSleepService;
import app.myono.service.HealthStepsService;
import app.myono.service.HistoryAndRecordsService;
import app.myono.service.MemoryService;
import app.myono.service.NextWorkoutService;
import app.myono.service.NutritionService;
import app.myono.service.OneShotCoach;
import app.myono.service.OpenInjuries;
import app.myono.service.PlannedSessionService;
import app.myono.service.TrainingHistoryService;
import app.myono.service.TrainingPlanService;
import app.myono.service.UserService;
import app.myono.service.WeightLogService;
import app.myono.service.WorkoutSessionService;

/**
 * <b>Il monitor sulla home non paga niente di più</b> (27/09): il parere del mattino sul cibo si scrive una
 * volta al giorno, sulla prima delle due pagine aperta, e l'altra lo legge.
 *
 * <p>Il monitor porta la carta del coach, e la carta chiede il parere da sola quando è da scrivere (dal 26/09
 * su {@code /diet}: la prima apertura dopo le 04:00). Sulla home la stessa carta lo chiede con lo stesso segno
 * ({@code auto=true}) e lo stesso controllo: la home lo mette fra i riquadri da scrivere con la regola di
 * {@code /diet} ({@code DashboardCommentService.nutritionAdviceDue}), e {@code generate} con il segno guarda di
 * nuovo se è ancora dovuto prima di pagare. Qui le due pagine rese dai loro controller veri, le richieste che la
 * pagina manda da sola prese dal markup e mandate al controller vero dei pareri, sul servizio vero, con il
 * fornitore finto: si conta quante volte il fornitore è chiamato.
 */
class TheMonitorOnTheHomePaysNothingMoreTest {

    private static final UUID ATHLETE = BodyPages.ATHLETE;

    private final Map<DashboardBox, BoxAdvice> onFile = new EnumMap<>(DashboardBox.class);

    /** Il registro dei pareri, in memoria: quello che {@code write} mette è quello che si rilegge dopo. */
    private final DashboardCommentRepository repository = new DashboardCommentRepository(null) {
        @Override
        public Map<DashboardBox, BoxAdvice> advice(UUID userId) {
            return new EnumMap<>(onFile);
        }

        @Override
        public void write(UUID userId, DashboardBox box, LocalDate day, String comment, String factsFingerprint) {
            BoxAdvice before = onFile.get(box);
            int writes = before != null && day.equals(before.day()) ? before.writesToday() + 1 : 1;
            onFile.put(box, new BoxAdvice(comment, Instant.parse("2026-09-26T06:30:00Z"), day, false, writes,
                    factsFingerprint));
        }
    };

    /** Il fornitore finto: ogni chiamata qui è una chiamata pagata. */
    private final OneShotCoach provider = mock(OneShotCoach.class);
    private DashboardCommentService service;
    private MockMvc advice;

    @BeforeEach
    void setUp() {
        LocalDate day = BodyPages.NOW.today();
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.now(ATHLETE)).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), day, LocalTime.of(8, 30)));
        UserService users = mock(UserService.class);
        when(users.getCoachTones(ATHLETE)).thenReturn(new CoachTones(CoachTone.BALANCED, CoachTone.BALANCED));
        when(users.getProfile(ATHLETE)).thenThrow(new IllegalStateException("no profile yet"));
        PlannedSessionService planned = mock(PlannedSessionService.class);
        when(planned.agenda(ATHLETE)).thenReturn(new app.myono.service.PlannedSessionService.Agenda("planned", java.util.List.of()));
        DashboardService dashboard = mock(DashboardService.class);
        when(dashboard.summaryFor(ATHLETE)).thenReturn(mock(DashboardSummary.class));
        NutritionService nutrition = mock(NutritionService.class, RETURNS_DEEP_STUBS);
        when(nutrition.today(ATHLETE)).thenReturn(new NutritionDay(day, List.of(),
                new NutritionDay.Targets(2200, 280, 120, 65, false, false)));
        when(nutrition.card(ATHLETE)).thenAnswer(ask -> new app.myono.service.NutritionService.Card(nutrition.today(ATHLETE), null));
        NextWorkoutService nextWorkout = mock(NextWorkoutService.class);
        when(nextWorkout.forAthlete(any(), any())).thenReturn(new app.myono.dto.NextWorkout(List.of(), false, null, false));
        service = new DashboardCommentService(repository, provider, dashboard, nutrition,
                mock(DailyEnergyService.class, RETURNS_DEEP_STUBS), mock(TrainingPlanService.class),
                mock(WorkoutSessionService.class), mock(UserGoalRepository.class), mock(MemoryService.class),
                clock, users, mock(TrainingHistoryService.class), nextWorkout, planned,
                mock(WeightLogService.class), mock(HealthSleepService.class), mock(HealthStepsService.class),
                mock(AthleteEventService.class, RETURNS_DEEP_STUBS),
                new OpenInjuries(mock(HistoryAndRecordsService.class), org.mockito.Mockito.mock(app.myono.repository.PainReportRepository.class)), new CoachTopicPolicy(),
                mock(ActivityQueryService.class), new app.myono.service.DaysOff(new app.myono.service.WeekAvailabilityService(mock(app.myono.repository.WeekAvailabilityRepository.class))));
        when(provider.askForAdvice(any(), anyString(), anyString(), org.mockito.ArgumentMatchers.<java.util.function.Supplier<String>>any(), any()))
                .thenReturn(GymCoachReply.answered("<p>Colazione con le proteine, oggi.</p>"));
        advice = MockMvcBuilders.standaloneSetup(new DashboardCommentController(service, BodyPages.signedIn(), org.mockito.Mockito.mock(app.myono.service.PainFollowUp.class), org.mockito.Mockito.mock(app.myono.service.AthleteClock.class), new app.myono.service.AthleteTouches(), org.mockito.Mockito.mock(app.myono.service.AiBudgetGuard.class))).build();
    }

    /** La home, con quello che il servizio vero dice dei pareri: cosa c'è, e cosa è da scrivere. */
    private String home() throws Exception {
        HomePages home = new HomePages();
        when(home.comments.onFile(ATHLETE)).thenAnswer(ask -> service.onFile(ATHLETE));
        when(home.comments.stored(eq(ATHLETE), any())).thenAnswer(ask -> service.stored(ATHLETE, ask.getArgument(1)));
        when(home.comments.needingAdvice(eq(ATHLETE), any(), any(), any(), any(), any()))
                .thenAnswer(ask -> service.needingAdvice(ATHLETE, ask.getArgument(1), ask.getArgument(2), ask.getArgument(3),
                        ask.getArgument(4), ask.getArgument(5)));
        return home.render(Map.of());
    }

    /** {@code /diet}, con quello che il servizio vero dice del parere del cibo. */
    private String foodPage() {
        BodyPages.Diet diet = new BodyPages.Diet();
        when(diet.food.comments.stored(ATHLETE)).thenAnswer(ask -> service.stored(ATHLETE));
        when(diet.food.comments.nutritionAdviceDue(eq(ATHLETE), any()))
                .thenAnswer(ask -> service.nutritionAdviceDue(ATHLETE, ask.getArgument(1)));
        return BodyPages.render("diet/index", diet.get(Map.of()).model());
    }

    /** La richiesta che la carta del coach sul cibo manda da sola mentre la pagina si disegna, o null. */
    private static String askedByItself(String page) {
        String coach = TemplatePages.element(page, "id=\"comment-nutrition\"");
        assertThat(coach).as("la carta del coach sul cibo c'è").isNotEmpty();
        Matcher asked = Pattern.compile("hx-post=\"([^\"]+)\"[^>]*hx-trigger=\"load").matcher(
                TheWeightSheetComesBackAsTypedTest.opening(coach));
        return asked.find() ? asked.group(1) : null;
    }

    private void send(String url) throws Exception {
        advice.perform(MockMvcRequestBuilders.post(url)).andReturn();
    }

    private void paid(int times) {
        verify(provider, times(times)).askForAdvice(eq(ATHLETE), eq("box-nutrition"), anyString(), org.mockito.ArgumentMatchers.<java.util.function.Supplier<String>>any(), any());
    }

    @Test
    @DisplayName("la home per prima: il parere si scrive lì, una volta; poi /diet e la home lo leggono e basta")
    void theHomeFirst() throws Exception {
        String asked = askedByItself(home());
        assertThat(asked).as("sulla home la richiesta della pagina si dice sua").isEqualTo("/dashboard/comment/nutrition?auto=true");
        send(asked);
        paid(1);

        assertThat(askedByItself(foodPage())).as("/diet non lo chiede più").isNull();
        String again = home();
        assertThat(askedByItself(again)).as("né la home ricaricata").isNull();
        assertThat(TemplatePages.element(again, "id=\"comment-nutrition\"")).contains("Colazione con le proteine, oggi.");
        paid(1);
    }

    @Test
    @DisplayName("/diet per prima: la home trova il parere scritto e non lo chiede")
    void theFoodPageFirst() throws Exception {
        String asked = askedByItself(foodPage());
        assertThat(asked).isEqualTo("/dashboard/comment/nutrition?auto=true");
        send(asked);

        String home = home();
        assertThat(askedByItself(home)).isNull();
        assertThat(TemplatePages.element(home, "id=\"comment-nutrition\"")).contains("Colazione con le proteine, oggi.");
        paid(1);
    }

    /**
     * Le due pagine aperte insieme alle 8, prima che la prima risposta arrivi: tutte e due mandano la loro
     * richiesta, e la seconda trova il parere scritto dalla prima ({@code generate} ricontrolla).
     */
    @Test
    @DisplayName("le due pagine aperte insieme: due richieste della pagina, una chiamata pagata")
    void bothPagesOpenTogether() throws Exception {
        String fromHome = askedByItself(home());
        String fromFood = askedByItself(foodPage());
        assertThat(fromHome).isEqualTo(fromFood).isNotNull();

        send(fromHome);
        send(fromFood);
        paid(1);
    }

    @Test
    @DisplayName("con il parere di oggi già scritto, la home lo mostra e non chiama nessuno")
    void nothingWhenWritten() throws Exception {
        onFile.put(DashboardBox.NUTRITION, new BoxAdvice("<p>Scritto stamattina.</p>", Instant.parse("2026-09-26T05:00:00Z"),
                BodyPages.NOW.today(), false, 1, null));

        String home = home();

        assertThat(askedByItself(home)).isNull();
        assertThat(TemplatePages.element(home, "id=\"comment-nutrition\"")).contains("Scritto stamattina.");
        verify(provider, never()).askForAdvice(any(), anyString(), anyString(), org.mockito.ArgumentMatchers.<java.util.function.Supplier<String>>any(), any());
    }
}
