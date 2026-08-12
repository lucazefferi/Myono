package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;

import app.koraei.dto.ActivityFilter;
import app.koraei.dto.ActivityPage;
import app.koraei.dto.DashboardSummary;
import app.koraei.model.MemorySource;
import app.koraei.repository.WorkoutSessionRepository;

/**
 * The security tests for tool calling (spec §13.4, ADR-10).
 *
 * <p>The design claim being verified is specific: the language model <em>cannot express</em> a
 * request for another athlete's data, because the athlete's identity is not part of any tool's
 * signature. It arrives from the server through the execution context.
 *
 * <p>That claim is worth testing rather than trusting, because the model's input includes text the
 * athlete wrote — and text an attacker may have planted in it.
 */
class CoachToolsIsolationTest {

    private ActivityQueryService activities;
    private DashboardService dashboard;
    private MemoryService memory;
    private UserService users;
    private WorkoutSessionRepository workoutSessions;
    private AthleteClock clock;
    private CoachTools tools;

    private final UUID athlete = UUID.randomUUID();
    private final UUID otherAthlete = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        activities = mock(ActivityQueryService.class);
        dashboard = mock(DashboardService.class);
        memory = mock(MemoryService.class);
        users = mock(UserService.class);
        workoutSessions = mock(WorkoutSessionRepository.class);
        // Every date the coach is given is now the athlete's own, not UTC. A fixed zone here keeps
        // these isolation tests about isolation: what they assert is which user id reaches the
        // query, and that must not start depending on where the machine running them is.
        clock = mock(AthleteClock.class);
        when(clock.zoneOf(any(UUID.class))).thenReturn(java.time.ZoneId.of("Europe/Rome"));
        when(clock.today(any(UUID.class)))
                .thenReturn(java.time.LocalDate.now(java.time.ZoneId.of("Europe/Rome")));
        tools = new CoachTools(activities, dashboard, memory, users, workoutSessions, clock);

        when(activities.list(any(), any(), org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn(new ActivityPage(List.of(), 0, 0, 0, List.of()));
        when(dashboard.summaryFor(any()))
                .thenReturn(new DashboardSummary(0, 0, null, List.of(),
                        new DashboardSummary.VolumeBasis(0, false), List.of(), List.of(),
                        DashboardSummary.PlannedWeek.none()));
        when(workoutSessions.findByUserIdOrderByStartedAtDesc(any(), any()))
                .thenReturn(List.of());
    }

    private ToolContext contextFor(UUID userId) {
        return new ToolContext(Map.of(CoachTools.USER_ID_KEY, userId));
    }

    @Test
    @DisplayName("no tool accepts a user id as a parameter")
    void noToolExposesTheTenant() {
        // The core guarantee. If a tool ever took a userId argument, the model could be talked
        // into supplying someone else's - so the absence is asserted mechanically rather than by
        // reading the code.
        for (Method method : CoachTools.class.getDeclaredMethods()) {
            if (!method.isAnnotationPresent(Tool.class)) {
                continue;
            }
            for (var parameter : method.getParameters()) {
                boolean looksLikeATenant = parameter.getType() == UUID.class
                        || parameter.getName().toLowerCase().contains("user")
                        || parameter.getName().toLowerCase().contains("athlete");
                assertThat(looksLikeATenant)
                        .as("tool %s must not accept a tenant parameter (%s)",
                                method.getName(), parameter.getName())
                        .isFalse();
            }
        }
    }

    @Test
    @DisplayName("every tool reads the athlete from the server-supplied context")
    void toolsUseTheContextIdentity() {
        tools.getTodayWorkout(contextFor(athlete));

        // The query is made for the athlete in the context, and for nobody else.
        verify(activities).list(eq(athlete), any(ActivityFilter.class), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    @DisplayName("a tool called without an athlete in the context fails loudly")
    void refusesToRunWithoutIdentity() {
        // Running a query without knowing whose data it touches is the one thing that must never
        // happen quietly.
        assertThatThrownBy(() -> tools.getTodayWorkout(new ToolContext(Map.of())))
                .isInstanceOf(IllegalStateException.class);

        assertThatThrownBy(() -> tools.getTrainingLoad(null))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("a forged user id in the context payload is still just one athlete")
    void contextIdentityIsNotDerivedFromModelInput() {
        // Even if a tool ran with a different context, it can only ever read that athlete's data:
        // there is no parameter through which a second identity could enter.
        tools.getTrainingLoad(contextFor(otherAthlete));

        verify(dashboard).summaryFor(otherAthlete);
    }

    @Test
    @DisplayName("the only writing tool can just add a note to the caller's own memory")
    void writeToolIsHarmless() {
        when(memory.remember(any(), any(), any())).thenReturn(true);

        tools.saveAthleteNote("Achilles pain since Monday", contextFor(athlete));

        // No tool deletes or modifies data (spec §7.8): a model steered by planted text has
        // nothing destructive within reach.
        verify(memory).remember(eq(athlete), eq("Achilles pain since Monday"), eq(MemorySource.CHAT_NOTE));
    }

    @Test
    @DisplayName("day arguments are clamped to the documented range")
    void clampsOutOfRangeArguments() {
        // The description tells the model 7 to 90; the code enforces it, because a description is
        // a request and enforcement is a guarantee.
        Map<String, Object> tooSmall = tools.comparePeriods(-500, contextFor(athlete));
        Map<String, Object> tooLarge = tools.comparePeriods(10_000, contextFor(athlete));

        assertThat(tooSmall.get("periodDays")).isEqualTo(7);
        assertThat(tooLarge.get("periodDays")).isEqualTo(90);
    }

    @Test
    @DisplayName("memory searches are scoped to the caller")
    void memorySearchIsScoped() {
        when(memory.recall(any(), any())).thenReturn(List.of());

        tools.searchTrainingMemory("knee", contextFor(athlete));

        verify(memory).recall(eq(athlete), eq("knee"));
    }
}
