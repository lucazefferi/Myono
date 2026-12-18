package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AthleteNow;
import app.myono.model.CycleStatus;
import app.myono.model.DashboardBox;
import app.myono.repository.DashboardCommentRepository;
import app.myono.repository.MacroCycleRepository;
import app.myono.repository.UserGoalRepository;

/**
 * Luca, 18/12, on «Myono dice» with no plan open: <i>«non deve parlare di piano rispettato, anzi deve consigliare di aprire un
 * piano di allenamento»</i>. The coach read «il piano segna riposo per il resto della settimana» off the calendar. Run, not read:
 * the prompt of every box, from the real service.
 */
class WithoutAPlanTheCoachSaysSoTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final AthleteNow NOW = new AthleteNow(ZoneId.of("Europe/Rome"), LocalDate.of(2026, 12, 18), LocalTime.of(8, 7));

    private static DashboardCommentService home(long openPlans) {
        MacroCycleRepository cycles = mock(MacroCycleRepository.class);
        when(cycles.countByUserIdAndStatus(ATHLETE, CycleStatus.ACTIVE)).thenReturn(openPlans);
        DashboardService dashboard = mock(DashboardService.class);
        when(dashboard.summaryFor(any())).thenReturn(mock(app.myono.dto.DashboardSummary.class));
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
                new DaysOff(new WeekAvailabilityService(mock(app.myono.repository.WeekAvailabilityRepository.class))),
                null, null);
        service.setOpenPlans(new OpenPlans(cycles));
        return service;
    }

    @Test
    @DisplayName("senza un piano aperto ogni riquadro che consiglia lo sa, e il consiglio in testa propone di aprirne uno")
    void noPlanIsSaid() {
        DashboardCommentService service = home(0);
        for (DashboardBox box : DashboardBox.values()) {
            String prompt = service.contextFor(ATHLETE, NOW, box);
            if (box == DashboardBox.LAST_SESSION) {
                assertThat(prompt).as(box.name()).doesNotContain("THE TRAINING PLAN");
            } else {
                assertThat(prompt).as(box.name()).contains(OpenPlans.NONE_OPEN);
            }
        }
    }

    @Test
    @DisplayName("con un piano aperto il blocco non c'è")
    void aPlanOpenSaysNothing() {
        DashboardCommentService service = home(1);
        for (DashboardBox box : DashboardBox.values()) {
            assertThat(service.contextFor(ATHLETE, NOW, box)).as(box.name()).doesNotContain("THE TRAINING PLAN");
        }
    }
}
