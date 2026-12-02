package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.ActivitySummary;
import app.myono.dto.AthleteNow;
import app.myono.dto.DashboardSummary;
import app.myono.model.DashboardBox;
import app.myono.model.SportType;
import app.myono.repository.DashboardCommentRepository;
import app.myono.repository.UserGoalRepository;

/**
 * «Valuta questo allenamento» legge l'allenamento e niente altro (02/12, Luca, con una valutazione di una palestra che non
 * diceva una serie e parlava della Forza di domani: <i>«La valutazione deve SEMPRE entrare nel merito di cosa ho fatto
 * [...] le serie che ho fatto, quelle che non ho fatto, dove sono salito di carico o dove sono sceso [...] anche correlata a
 * dolori o infortuni che ho aperti»</i>, <i>«perché il box della valutazione di un allenamento mi parla di cosa c'è in
 * programma il giorno dopo?»</i>, e <i>«Dovrebbe confrontare lo storico e ricavarne un trend»</i>; la settimana e il giorno
 * dopo solo <i>«se ha senso nell'ottica di giudicare l'allenamento in questione»</i>). Il contesto eseguito,
 * non letto nel sorgente.
 */
class TheWorkoutIsAssessedOnItsOwnTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 2);
    private static final AthleteNow NOW = new AthleteNow(ROME, TODAY, LocalTime.of(5, 22));

    @Test
    @DisplayName("una palestra: le serie, l'andamento, i dolori aperti; domani solo come ragione; mai le date segnate")
    void aGymWorkoutIsReadSetBySet() {
        UUID session = UUID.randomUUID();
        ActivitySummary gym = new ActivitySummary(UUID.randomUUID(), Instant.parse("2026-12-01T13:06:00Z"),
                SportType.STRENGTH.id(), "Spinta", 3601, null, null, null, null, null, null, null, 265,
                "IN_APP", session, null, null, null);
        WorkoutSessionService workouts = mock(WorkoutSessionService.class, RETURNS_DEEP_STUBS);
        when(workouts.whatWasDone(ATHLETE, session)).thenReturn(Optional.of(
                "\nWORKOUT: Spinta\n- Set 3: planned 8 reps, 60 kg - NOT DONE\nTREND OF EACH EXERCISE ...\n"));
        OpenInjuries injuries = mock(OpenInjuries.class);
        doAnswer(call -> ((StringBuilder) call.getArgument(0)).append("OPEN PAIN: right knee, 4/10\n"))
                .when(injuries).appendTo(any(StringBuilder.class), eq(ATHLETE), any());
        ScheduledSessions scheduled = mock(ScheduledSessions.class);
        doAnswer(call -> ((StringBuilder) call.getArgument(0)).append("TOMORROW: Forza, legs\n"))
                .when(scheduled).appendTo(any(StringBuilder.class), eq(ATHLETE), any(), any(), any());
        AthleteEventService events = mock(AthleteEventService.class, RETURNS_DEEP_STUBS);

        ChatHistoryService chats = mock(ChatHistoryService.class);
        when(chats.latestFromTheCoach(eq(ATHLETE), any())).thenReturn(Optional.of("Abbassa i carichi del 10% oggi."));

        String prompt = service(summaryOf(gym), workouts, injuries, scheduled, events, chats)
                .contextFor(ATHLETE, NOW, DashboardBox.LAST_SESSION);

        assertThat(prompt).contains("THE WORKOUT TO ASSESS")
                .contains("- Set 3: planned 8 reps, 60 kg - NOT DONE")
                .contains("TREND OF EACH EXERCISE")
                .contains("OPEN PAIN: right knee")
                .contains("THIS WORKOUT WAS NOT TODAY: it was 1 day ago")
                .contains("THE PLAN AROUND IT - only as a reason to judge the workout above")
                .contains("TOMORROW: Forza, legs")
                .as("un consiglio accettato in chat è una ragione per giudicare")
                .contains("Abbassa i carichi del 10% oggi.")
                .contains("NEVER review the plan")
                .doesNotContain("the next sessions in their calendar")
                .doesNotContain("WHAT WAS ACTUALLY IN THE RECENT GYM SESSIONS");
        verify(events, never()).forThePrompt(any(), any(), any());
    }

    @Test
    @DisplayName("una corsa contro le corse prima: la media, la direzione e i metri per battito, contati in Java")
    void aRunHasItsTrend() {
        ActivitySummary run = run("2026-12-01T17:00:00Z", 300.0, 150);
        List<ActivitySummary> before = List.of(run("2026-11-29T17:00:00Z", 310.0, 152),
                run("2026-11-27T17:00:00Z", 315.0, 151), run("2026-11-25T17:00:00Z", 325.0, 153),
                run("2026-11-23T17:00:00Z", 330.0, 154));

        String trend = DashboardCommentService.trendAgainst(run, before);

        assertThat(trend).contains("THE TREND")
                .contains("- pace (min/km, lower is faster): this session 5:00, mean of the 4 before: 5:20;"
                        + " before it they went from 5:28 to 5:13")
                .contains("- metres per heartbeat (higher is more efficient): this session 1.33");
        assertThat(DashboardCommentService.trendAgainst(run, List.of())).isEmpty();
    }

    private static ActivitySummary run(String when, double pace, int heart) {
        return new ActivitySummary(UUID.randomUUID(), Instant.parse(when), SportType.RUNNING.id(), null, 2400, 8000.0,
                pace, heart, null, null, null, null, 500, "HEALTHKIT", null, null, null, null);
    }

    private static DashboardService summaryOf(ActivitySummary... recent) {
        DashboardService dashboard = mock(DashboardService.class);
        DashboardSummary summary = mock(DashboardSummary.class);
        when(summary.recentActivities()).thenReturn(List.of(recent));
        when(dashboard.summaryFor(any())).thenReturn(summary);
        return dashboard;
    }

    private static DashboardCommentService service(DashboardService dashboard, WorkoutSessionService workouts,
            OpenInjuries injuries, ScheduledSessions scheduled, AthleteEventService events, ChatHistoryService chats) {
        PlannedSessionService planned = mock(PlannedSessionService.class, RETURNS_DEEP_STUBS);
        when(planned.plannedFor(eq(ATHLETE), any())).thenReturn(List.of());
        ActivityQueryService activities = mock(ActivityQueryService.class);
        when(activities.lapsOf(eq(ATHLETE), any())).thenReturn(Map.of());
        return new DashboardCommentService(mock(DashboardCommentRepository.class),
                mock(OneShotCoach.class), dashboard,
                mock(NutritionService.class, RETURNS_DEEP_STUBS), mock(DailyEnergyService.class, RETURNS_DEEP_STUBS),
                mock(TrainingPlanService.class, RETURNS_DEEP_STUBS), workouts,
                mock(UserGoalRepository.class), mock(MemoryService.class, RETURNS_DEEP_STUBS),
                mock(AthleteClock.class, RETURNS_DEEP_STUBS), mock(UserService.class, RETURNS_DEEP_STUBS),
                mock(TrainingHistoryService.class, RETURNS_DEEP_STUBS), mock(NextWorkoutService.class, RETURNS_DEEP_STUBS),
                planned, mock(WeightLogService.class, RETURNS_DEEP_STUBS),
                mock(HealthSleepService.class), mock(HealthStepsService.class), events, injuries,
                new CoachTopicPolicy(), activities,
                new DaysOff(new WeekAvailabilityService(mock(app.myono.repository.WeekAvailabilityRepository.class))),
                scheduled, chats);
    }
}
