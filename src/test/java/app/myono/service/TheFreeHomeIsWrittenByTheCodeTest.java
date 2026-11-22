package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.BoxAdvice;
import app.myono.dto.GymCoachReply;
import app.myono.model.DashboardBox;
import app.myono.model.PlanInForce;
import app.myono.repository.DashboardCommentRepository;
import app.myono.repository.UserGoalRepository;

/**
 * I commenti della Home del Gratuito li scrive il codice, senza il modello (22/11, lotto 6; DECISIONI 2026-11-21 (6) «I piani», la
 * leva 1 del business plan: i commenti automatici erano due terzi della spesa misurata). Il servizio non chiede niente,
 * non mostra niente di scritto dal modello prima, e una richiesta scritta a mano si ferma prima di ogni lettura; da Pro in
 * su la strada è quella di sempre.
 */
class TheFreeHomeIsWrittenByTheCodeTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private final DashboardCommentRepository comments = mock(DashboardCommentRepository.class);
    private final OneShotCoach coach = mock(OneShotCoach.class);
    private final DashboardService dashboard = mock(DashboardService.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final PlannedSessionService planned = mock(PlannedSessionService.class);

    private DashboardCommentService on(PlanInForce plan) {
        DashboardCommentService service = new DashboardCommentService(comments, coach, dashboard,
                mock(NutritionService.class), mock(DailyEnergyService.class), mock(TrainingPlanService.class),
                mock(WorkoutSessionService.class), mock(UserGoalRepository.class), mock(MemoryService.class), clock,
                mock(UserService.class), mock(TrainingHistoryService.class), mock(NextWorkoutService.class), planned,
                mock(WeightLogService.class), mock(HealthSleepService.class), mock(HealthStepsService.class),
                mock(AthleteEventService.class, RETURNS_DEEP_STUBS),
                new OpenInjuries(mock(HistoryAndRecordsService.class), mock(app.myono.repository.PainReportRepository.class)),
                new CoachTopicPolicy(), mock(ActivityQueryService.class),
                new DaysOff(new WeekAvailabilityService(mock(app.myono.repository.WeekAvailabilityRepository.class))));
        service.setPlanFeatures(TestPlans.on(plan));
        return service;
    }

    @Test
    @DisplayName("Gratuito: nessun riquadro da scrivere, nessun parere del cibo, e il modello non si chiama per nessuna strada")
    void theFreeHomeAsksNothing() {
        DashboardCommentService free = on(PlanInForce.FREE);

        assertThat(free.needingAdvice(ATHLETE, mock(app.myono.dto.DashboardSummary.class), Map.of(), java.util.List::of,
                null)).isEmpty();
        assertThat(free.nutritionAdviceDue(ATHLETE, null)).isFalse();
        for (DashboardBox box : DashboardBox.values()) {
            GymCoachReply reply = free.generate(ATHLETE, box, false);
            assertThat(reply.isAnswered()).isFalse();
            assertThat(reply.messageKey()).isEqualTo("plan.feature.homeComments");
            assertThat(DashboardCommentService.isNotInThePlan(reply)).isTrue();
        }
        verifyNoInteractions(coach, dashboard, planned, clock);
    }

    @Test
    @DisplayName("Gratuito: un commento scritto dal modello prima del suo piano non si mostra più, firmato «Myono dice»")
    void theFreeHomeShowsNoOldComment() {
        when(comments.advice(ATHLETE)).thenReturn(Map.of(DashboardBox.LOAD, mock(BoxAdvice.class)));

        assertThat(on(PlanInForce.FREE).stored(ATHLETE)).isEmpty();
    }

    @Test
    @DisplayName("Pro, Premium, prova e Senza limiti: il commento si scrive come sempre, dai fatti di oggi")
    void thePaidHomeIsWrittenByTheCoach() {
        for (PlanInForce plan : TestPlans.FROM_PRO) {
            DashboardCommentService paid = on(plan);
            try {
                paid.generate(ATHLETE, DashboardBox.LOAD, false);
            } catch (RuntimeException deeperThanThisTest) {
                // I finti finiscono qui sotto: conta che la scrittura sia partita.
            }
            assertThat(DashboardCommentService.isNotInThePlan(GymCoachReply.answered("<p>x</p>"))).isFalse();
        }
        verify(clock, org.mockito.Mockito.times(TestPlans.FROM_PRO.size())).now(any(UUID.class));
    }
}
