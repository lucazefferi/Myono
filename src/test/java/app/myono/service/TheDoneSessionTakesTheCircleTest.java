package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.WeekAtAGlance;
import app.myono.model.PlannedSession;
import app.myono.model.SessionKind;
import app.myono.model.SportType;
import app.myono.repository.ActivityRepository;
import app.myono.repository.PlannedSessionRepository;

/**
 * Nel cerchio del giorno va la seduta fatta.
 *
 * <p><b>Il difetto</b> (Luca, 02/10, con la striscia della home): venerdì palestra e camminata in programma,
 * fatta solo la camminata - <i>«Ho fatto solo camminata ma considera fatta anche palestra»</i>. Il cerchio si
 * riempie per il giorno ({@code day-done}: una seduta fatta basta) e disegnava la prima in ordine di lettura, la
 * palestra: piena, quindi fatta. La spunta era giusta, sulla camminata sotto. Scelto da Luca: nel cerchio la
 * fatta, la palestra sotto da fare.
 */
class TheDoneSessionTakesTheCircleTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate FRIDAY = LocalDate.of(2026, 10, 2);

    private final PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
    private final ActivityRepository activities = mock(ActivityRepository.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final PlannedSessionService planned = new PlannedSessionService(sessions, activities,
            mock(TrainingPlanService.class), clock, mock(DashboardService.class),
            mock(MemoryService.class));

    @Test
    @DisplayName("palestra da fare e camminata fatta: nel cerchio la camminata, la palestra sotto e non fatta")
    void theWalkTakesTheCircle() {
        PlannedSession gym = new PlannedSession(ATHLETE);
        gym.describe(SportType.STRENGTH, FRIDAY, null, null, (short) 60, null, null);
        gym.classify(SessionKind.STRENGTH);
        PlannedSession walk = new PlannedSession(ATHLETE);
        walk.describe(SportType.WALKING, FRIDAY, null, null, (short) 30, null, null);
        walk.fulfilledBy(UUID.randomUUID());
        when(clock.today(ATHLETE)).thenReturn(FRIDAY);
        when(clock.zoneOf(ATHLETE)).thenReturn(ZoneId.of("Europe/Rome"));
        when(sessions.between(eq(ATHLETE), any(), any())).thenReturn(List.of(gym, walk));
        when(activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(eq(ATHLETE), any(), any()))
                .thenReturn(List.of());

        WeekAtAGlance.Day friday = planned.thisWeek(ATHLETE).days().stream()
                .filter(day -> day.day().equals(FRIDAY)).findFirst().orElseThrow();

        assertThat(friday.state()).as("il giorno è fatto: il cerchio si riempie").isEqualTo(WeekAtAGlance.State.DONE);
        assertThat(friday.primary().name()).as("quindi nel cerchio va quella fatta").isEqualTo("walking");
        assertThat(friday.primary().done()).isTrue();
        assertThat(friday.others()).extracting(WeekAtAGlance.Sport::name, WeekAtAGlance.Sport::done)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("strength", false));
    }
}
