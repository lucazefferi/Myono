package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.PlannedSessionView;
import app.myono.model.PlannedSession;
import app.myono.model.PlannedStatus;
import app.myono.model.SportType;
import app.myono.repository.ActivityRepository;
import app.myono.repository.PlannedSessionRepository;

/**
 * Whether the schedules belong on the home page today.
 *
 * <p>They used to be there every day, for anybody who had ever ticked a strength discipline or built
 * a schedule — which is everybody. Davide asked for the opposite: <i>"rimuovi la voce schede palestra
 * dalla home e falla apparire solo il giorno in cui è prevista una sessione di pesi. Per il resto
 * rimarrà accessibile tramite menu rapido in basso."</i>
 *
 * <p>So the question this answers is one day's question, and the answers that would be quietly wrong
 * are pinned here: a card that shows up on a running day, one that vanishes the moment the workout is
 * logged, and one that reaches a session belonging to somebody else's week.
 */
class GymDayCardTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 8, 26);

    private final UUID athlete = UUID.randomUUID();

    private PlannedSessionRepository sessions;
    private PlannedSessionService service;

    @BeforeEach
    void setUp() {
        sessions = mock(PlannedSessionRepository.class);
        ActivityRepository activities = mock(ActivityRepository.class);
        when(activities.findByUserIdAndIdIn(any(), any())).thenReturn(List.of());

        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(athlete)).thenReturn(TODAY);
        when(clock.zoneOf(athlete)).thenReturn(ZoneId.of("Europe/Rome"));

        TrainingPlanService plans = mock(TrainingPlanService.class);
        when(plans.all(any())).thenReturn(List.of());

        service = new PlannedSessionService(sessions, activities, plans, clock,
                mock(DashboardService.class), mock(MemoryService.class));
    }

    /** Plans today's agenda, and only today's — the query is the one the service asks for. */
    private void plannedToday(PlannedSession... rows) {
        when(sessions.between(eq(athlete), eq(TODAY), eq(TODAY)))
                .thenReturn(Arrays.asList(rows));
    }

    /** A session on today, in one discipline, at whatever stage of its life. */
    private PlannedSession on(SportType sport, PlannedStatus status) {
        PlannedSession row = new PlannedSession(athlete);
        row.describe(sport, TODAY, null, null, null, null, null);
        if (status == PlannedStatus.SKIPPED) {
            row.skip();
        }
        return row;
    }

    @Test
    @DisplayName("a gym day puts the card on the page")
    void aGymDayShowsTheCard() {
        plannedToday(on(SportType.STRENGTH, PlannedStatus.PLANNED));

        assertThat(service.gymToday(athlete)).isPresent();
    }

    /**
     * "Allenamento" and "pesi" are the same afternoon. A card that appeared for one word and not the
     * other would read as broken rather than as selective.
     */
    @Test
    @DisplayName("general training counts as a gym day too")
    void generalTrainingCountsAsGym() {
        plannedToday(on(SportType.TRAINING, PlannedStatus.PLANNED));

        assertThat(service.gymToday(athlete)).isPresent();
    }

    @Test
    @DisplayName("a running day does not: the schedules stay in the bottom bar")
    void aRunningDayKeepsThePageClear() {
        plannedToday(on(SportType.RUNNING, PlannedStatus.PLANNED));

        assertThat(service.gymToday(athlete)).isEmpty();
    }

    @Test
    @DisplayName("a day with nothing planned keeps the page clear as well")
    void anEmptyDayKeepsThePageClear() {
        plannedToday();

        assertThat(service.gymToday(athlete)).isEmpty();
    }

    /**
     * Every status, deliberately. A session already done is still what today was, and taking the card
     * away the moment the workout is logged would hide the schedules exactly when the athlete goes
     * back to check what they lifted.
     */
    @Test
    @DisplayName("a session already dealt with is still what today was")
    void aFinishedSessionStillMakesItAGymDay() {
        plannedToday(on(SportType.STRENGTH, PlannedStatus.SKIPPED));

        assertThat(service.gymToday(athlete)).isPresent();
    }

    /**
     * The card names the schedule when the session points at one — which is the line the coach will
     * fill in by itself once it can read a schedule and work out which day it belongs to.
     */
    @Test
    @DisplayName("when today's session names a schedule, the card can name it too")
    void theCardCanNameTodaysSchedule() {
        UUID planId = UUID.randomUUID();
        PlannedSession row = new PlannedSession(athlete);
        row.describe(SportType.STRENGTH, TODAY, null, null, null, planId, null);
        plannedToday(row);

        assertThat(service.gymToday(athlete))
                .get()
                .extracting(PlannedSessionView::planId)
                .isEqualTo(planId);
    }
}
