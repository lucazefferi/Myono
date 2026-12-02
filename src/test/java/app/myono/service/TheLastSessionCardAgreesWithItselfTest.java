package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.ActivitySummary;
import app.myono.dto.DashboardSummary;
import app.myono.dto.AthleteNow;
import app.myono.model.DashboardBox;
import app.myono.model.SportType;
import app.myono.repository.DashboardCommentRepository;
import app.myono.repository.UserGoalRepository;

/**
 * Il prompt dei riquadri della home non dice due cose diverse a se stesso (verifica del 22/11, chiesta da Davide: <i>«non
 * devono esserci buchi, zone grigie o possibili conflitti»</i>).
 */
class TheLastSessionCardAgreesWithItselfTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 22);
    private static final AthleteNow NOW = new AthleteNow(ROME, TODAY, LocalTime.of(9, 0));

    /**
     * Oggi nessun allenamento: il riquadro legge quello di ieri, e la lettura confronta il fatto con il programmato. Il
     * programma di ieri non arrivava, quindi il modello lo confrontava con quello di oggi o con niente.
     */
    @Test
    @DisplayName("senza allenamenti oggi, la carta riceve il programma del giorno della seduta che legge")
    void theCardReadsThePlanOfTheDayItReads() {
        ActivitySummary yesterday = new ActivitySummary(UUID.randomUUID(), Instant.parse("2026-11-21T16:00:00Z"),
                SportType.RUNNING.id(), null, 2293, 7010.0, 327.0, null, null, null, null, null, 574,
                "HEALTHKIT", null, null, null, null);
        DashboardService dashboard = mock(DashboardService.class);
        DashboardSummary summary = mock(DashboardSummary.class);
        when(summary.recentActivities()).thenReturn(List.of(yesterday));
        when(dashboard.summaryFor(any())).thenReturn(summary);
        PlannedSessionService planned = mock(PlannedSessionService.class, RETURNS_DEEP_STUBS);
        when(planned.plannedFor(eq(ATHLETE), any())).thenReturn(List.of());
        ActivityQueryService activities = mock(ActivityQueryService.class);
        when(activities.lapsOf(eq(ATHLETE), any())).thenReturn(Map.of());

        String prompt = service(dashboard, planned, activities).contextFor(ATHLETE, NOW, DashboardBox.LAST_SESSION);

        assertThat(prompt)
                .contains("THIS WORKOUT WAS NOT TODAY: it was 1 day ago")
                .contains("Nothing was planned for that day (2026-11-21, the day of the session above)")
                .as("e non quello di oggi, che non e' il giorno della seduta")
                .doesNotContain("Nothing was planned for today");
        org.mockito.Mockito.verify(planned).plannedFor(ATHLETE, LocalDate.of(2026, 11, 21));
    }

    /**
     * Il riquadro dell'ultima sessione diceva «niente su cosa sia, nemmeno come possibilità», e lo stesso prompt portava
     * WHEN IT HURTS (15/11), che chiede di dirlo come possibilità. Adesso la regola è una: quella del 15/11, con il limite
     * di questa carta - che non può chiedere il lato e il punto.
     */
    @Test
    @DisplayName("sul dolore la carta dell'ultima sessione rimanda a WHEN IT HURTS, non lo contraddice")
    void thePainRuleIsTheOneOfTheFifteenth() throws Exception {
        Method subject = DashboardCommentService.class.getDeclaredMethod("subjectRuleFor", DashboardBox.class);
        subject.setAccessible(true);
        String rule = (String) subject.invoke(null, DashboardBox.LAST_SESSION);

        assertThat(rule)
                .doesNotContain("not even as a possibility")
                .contains("only as WHEN IT HURTS allows")
                .contains("only where the side and the place are")
                .contains("leave")
                .contains("that reading to the chat");
        assertThat(SecureCoachPrompt.WHEN_IT_HURTS).contains("Always as possibilities, never as");
    }

    /**
     * Il consiglio in testa tocca tutte le aree (Davide, 22/11), e per il mangiare ha i fatti di oggi: senza, «THE EATING»
     * l'avrebbe scritto a memoria. Le cifre non le cita: il riquadro non si riscrive a ogni pasto.
     */
    @Test
    @DisplayName("il consiglio in testa ha il mangiare di oggi, con la regola di non citarne le cifre")
    void theHeadlineSeesTheEating() {
        DashboardService dashboard = mock(DashboardService.class);
        when(dashboard.summaryFor(any())).thenReturn(mock(DashboardSummary.class));
        String prompt = service(dashboard, mock(PlannedSessionService.class, RETURNS_DEEP_STUBS),
                mock(ActivityQueryService.class)).contextFor(ATHLETE, NOW, DashboardBox.LOAD);

        assertThat(prompt)
                .contains("THE EATING")
                .contains("THEIR EATING TODAY")
                .contains("never the grams or the calories")
                .contains("- Eaten so far today:");
    }

    private static DashboardCommentService service(DashboardService dashboard, PlannedSessionService planned,
            ActivityQueryService activities) {
        return new DashboardCommentService(mock(DashboardCommentRepository.class),
                mock(OneShotCoach.class), dashboard,
                mock(NutritionService.class, RETURNS_DEEP_STUBS), mock(DailyEnergyService.class, RETURNS_DEEP_STUBS),
                mock(TrainingPlanService.class, RETURNS_DEEP_STUBS), mock(WorkoutSessionService.class, RETURNS_DEEP_STUBS),
                mock(UserGoalRepository.class), mock(MemoryService.class, RETURNS_DEEP_STUBS),
                mock(AthleteClock.class, RETURNS_DEEP_STUBS), mock(UserService.class, RETURNS_DEEP_STUBS),
                mock(TrainingHistoryService.class, RETURNS_DEEP_STUBS), mock(NextWorkoutService.class, RETURNS_DEEP_STUBS),
                planned, mock(WeightLogService.class, RETURNS_DEEP_STUBS),
                mock(HealthSleepService.class), mock(HealthStepsService.class),
                mock(AthleteEventService.class, RETURNS_DEEP_STUBS),
                new OpenInjuries(mock(HistoryAndRecordsService.class), mock(app.myono.repository.PainReportRepository.class)),
                new CoachTopicPolicy(), activities,
                new DaysOff(new WeekAvailabilityService(mock(app.myono.repository.WeekAvailabilityRepository.class))),
                mock(ScheduledSessions.class), null);
    }
}
