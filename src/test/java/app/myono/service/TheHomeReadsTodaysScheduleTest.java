package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AthleteNow;
import app.myono.model.DashboardBox;
import app.myono.repository.DashboardCommentRepository;
import app.myono.repository.UserGoalRepository;

/**
 * I riquadri della Home leggono la scheda del giorno come la chat (13/11, DA-FARE §58). Dal 31/10 la chat aveva la seduta di
 * oggi e di domani con la scheda letta per intero ({@link ScheduledSessions}); i riquadri ne avevano solo il nome, e la Home
 * poteva consigliare le ripetute di domani senza sapere che la scheda di oggi era di gambe pesanti. Eseguito, non letto: il
 * prompt di ogni riquadro, reso dal servizio vero.
 */
class TheHomeReadsTodaysScheduleTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final AthleteNow NOW = new AthleteNow(ZoneId.of("Europe/Rome"), LocalDate.of(2026, 11, 13), LocalTime.of(9, 0));

    @Test
    @DisplayName("ogni riquadro che consiglia porta il blocco della scheda di oggi e di domani; l'ultima sessione no")
    void everyAdvisingBoxReadsTheSchedule() {
        ScheduledSessions scheduled = mock(ScheduledSessions.class);
        doAnswer(call -> ((StringBuilder) call.getArgument(0)).append(ScheduledSessions.HEADER)
                .append("- 2026-11-13 (today) strength, planned\n  loads: legs heavy\n"))
                .when(scheduled).appendTo(any(StringBuilder.class), eq(ATHLETE), eq(NOW.today()), eq(NOW.zone()), any());
        DashboardService dashboard = mock(DashboardService.class);
        org.mockito.Mockito.when(dashboard.summaryFor(any())).thenReturn(mock(app.myono.dto.DashboardSummary.class));
        DashboardCommentService service = new DashboardCommentService(mock(DashboardCommentRepository.class),
                mock(OneShotCoach.class), dashboard,
                mock(NutritionService.class, RETURNS_DEEP_STUBS), mock(DailyEnergyService.class, RETURNS_DEEP_STUBS),
                mock(TrainingPlanService.class, RETURNS_DEEP_STUBS), mock(WorkoutSessionService.class, RETURNS_DEEP_STUBS),
                mock(UserGoalRepository.class), mock(MemoryService.class, RETURNS_DEEP_STUBS),
                mock(AthleteClock.class, RETURNS_DEEP_STUBS), mock(UserService.class, RETURNS_DEEP_STUBS),
                mock(TrainingHistoryService.class, RETURNS_DEEP_STUBS), mock(NextWorkoutService.class, RETURNS_DEEP_STUBS),
                mock(PlannedSessionService.class, RETURNS_DEEP_STUBS), mock(WeightLogService.class, RETURNS_DEEP_STUBS),
                mock(HealthSleepService.class), mock(HealthStepsService.class),
                mock(AthleteEventService.class, RETURNS_DEEP_STUBS),
                new OpenInjuries(mock(HistoryAndRecordsService.class), mock(app.myono.repository.PainReportRepository.class)),
                new CoachTopicPolicy(), mock(ActivityQueryService.class),
                new LifestyleHours(new WeekAvailabilityService(mock(app.myono.repository.WeekAvailabilityRepository.class))),
                scheduled);

        for (DashboardBox box : DashboardBox.values()) {
            String prompt = service.contextFor(ATHLETE, NOW, box);
            if (box == DashboardBox.LAST_SESSION) {
                assertThat(prompt).as(box.name()).doesNotContain("TODAY AND TOMORROW, IN DETAIL");
            } else {
                assertThat(prompt).as(box.name()).contains("TODAY AND TOMORROW, IN DETAIL").contains("loads: legs heavy");
            }
        }
    }
}
