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
 * <b>Il monitor sulla home non paga niente di più</b> (27/09), e dal 01/12 il parere sul cibo lo paga solo il bottone
 * (Davide: <i>«Alimentazione deve essere a zero. Solo se l'utente clicca "come sto andando", a quel punto lì si conteggia, ma
 * va conteggiato sul suo budget, non su quello automatico»</i>).
 *
 * <p>Fino al 01/12 la carta del coach chiedeva da sola il parere del mattino, sulla prima delle due pagine aperta dopo le
 * 04:00, e queste prove contavano che si pagasse una volta. Adesso nessuna delle due lo chiede, una richiesta automatica
 * rimasta in una pagina di prima non paga niente, e il bottone paga come una domanda dell'atleta ({@code nutrition-asked},
 * fuori dalla corsia dei commenti). Le due pagine rese dai loro controller veri, le richieste mandate al controller vero dei
 * pareri, sul servizio vero, con il fornitore finto: si conta quante volte e come il fornitore è chiamato.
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
        advice = MockMvcBuilders.standaloneSetup(new DashboardCommentController(service, BodyPages.signedIn(), org.mockito.Mockito.mock(app.myono.service.PainFollowUp.class), org.mockito.Mockito.mock(app.myono.service.AthleteClock.class), new app.myono.service.AthleteTouches(), org.mockito.Mockito.mock(app.myono.service.AiBudgetGuard.class))).build();
    }

    /** La home, con quello che il servizio vero dice dei pareri: cosa c'è, e cosa è da scrivere. */
    private String home() throws Exception {
        HomePages home = new HomePages();
        when(home.comments.onFile(ATHLETE)).thenAnswer(ask -> service.onFile(ATHLETE));
        when(home.comments.stored(eq(ATHLETE), any())).thenAnswer(ask -> service.stored(ATHLETE, ask.getArgument(1)));
        when(home.comments.needingAdvice(eq(ATHLETE), any(), any(), any(), any()))
                .thenAnswer(ask -> service.needingAdvice(ATHLETE, ask.getArgument(1), ask.getArgument(2), ask.getArgument(3),
                        ask.getArgument(4)));
        return home.render(Map.of());
    }

    /** {@code /diet}, con quello che il servizio vero dice del parere del cibo. */
    private String foodPage() {
        BodyPages.Diet diet = new BodyPages.Diet();
        when(diet.food.comments.stored(ATHLETE)).thenAnswer(ask -> service.stored(ATHLETE));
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

    private void paidAsAdvice(int times) {
        verify(provider, times(times)).askForAdvice(eq(ATHLETE), anyString(), anyString(),
                org.mockito.ArgumentMatchers.<java.util.function.Supplier<String>>any(), any());
    }

    @Test
    @DisplayName("né la home né /diet chiedono il parere del cibo da sole, e una richiesta automatica di prima non paga")
    void nobodyAsksByItself() throws Exception {
        assertThat(askedByItself(home())).as("la home").isNull();
        assertThat(askedByItself(foodPage())).as("/diet").isNull();

        // Una pagina aperta prima del rilascio porta ancora la richiesta automatica.
        send("/dashboard/comment/nutrition?auto=true");
        paidAsAdvice(0);
        verify(provider, never()).ask(any(), anyString(), anyString(), anyString(), any());
    }

    @Test
    @DisplayName("il bottone paga come una domanda dell'atleta, non dalla corsia dei commenti, e il parere si vede")
    void theButtonPaysAsAQuestion() throws Exception {
        when(provider.ask(eq(ATHLETE), eq("nutrition-asked"), anyString(), anyString(), any()))
                .thenReturn(GymCoachReply.answered("<p>Colazione con le proteine, oggi.</p>"));

        send("/dashboard/comment/nutrition");

        verify(provider, times(1)).ask(eq(ATHLETE), eq("nutrition-asked"), anyString(), anyString(), any());
        paidAsAdvice(0);
        String home = home();
        assertThat(askedByItself(home)).isNull();
        assertThat(TemplatePages.element(home, "id=\"comment-nutrition\"")).contains("Colazione con le proteine, oggi.");
    }

    @Test
    @DisplayName("con il parere di oggi già scritto, la home lo mostra e non chiama nessuno")
    void nothingWhenWritten() throws Exception {
        onFile.put(DashboardBox.NUTRITION, new BoxAdvice("<p>Scritto stamattina.</p>", Instant.parse("2026-09-26T05:00:00Z"),
                BodyPages.NOW.today(), false, 1, null));

        String home = home();

        assertThat(askedByItself(home)).isNull();
        assertThat(TemplatePages.element(home, "id=\"comment-nutrition\"")).contains("Scritto stamattina.");
        paidAsAdvice(0);
        verify(provider, never()).ask(any(), anyString(), anyString(), anyString(), any());
    }
}
