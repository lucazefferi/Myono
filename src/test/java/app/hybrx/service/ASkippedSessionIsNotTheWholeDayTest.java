package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.DayPlan;
import app.hybrx.dto.WeekAtAGlance;
import app.hybrx.model.PlannedSession;
import app.hybrx.model.SessionKind;
import app.hybrx.model.SkipReason;
import app.hybrx.model.SportType;
import app.hybrx.repository.ActivityRepository;
import app.hybrx.repository.PlannedSessionRepository;

/**
 * S-086: una seduta saltata di proposito non rende saltato il giorno, e non è «in programma».
 *
 * <p>Riportato il 23/09 con quattro schermate: la chat ha spostato le ripetute a giovedì e tolto la
 * palestra di giovedì; il database era giusto, ma la home sbarrava tutto giovedì - la corsa appena
 * spostata compresa - un giorno prima di arrivarci, e il riquadro «In programma — domani» elencava
 * ancora la palestra. Qui la stessa settimana, mercoledì 23: palestra di giovedì saltata con
 * {@code CHOSE_NOT_TO}, ripetute di giovedì ancora da fare.
 */
class ASkippedSessionIsNotTheWholeDayTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate WEDNESDAY = LocalDate.of(2026, 9, 23);
    private static final LocalDate THURSDAY = WEDNESDAY.plusDays(1);

    private final PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
    private final ActivityRepository activities = mock(ActivityRepository.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final PlannedSessionService planned = new PlannedSessionService(sessions, activities,
            mock(TrainingPlanService.class), clock, mock(DashboardService.class),
            mock(MemoryService.class));

    private List<PlannedSession> thursday() {
        PlannedSession gym = new PlannedSession(ATHLETE);
        gym.describe(SportType.STRENGTH, THURSDAY, null, null, (short) 60, null, null);
        gym.classify(SessionKind.STRENGTH);
        gym.skip(SkipReason.CHOSE_NOT_TO);
        PlannedSession intervals = new PlannedSession(ATHLETE);
        intervals.describe(SportType.RUNNING, THURSDAY, null, new BigDecimal("8"), null, null,
                "Ripetute 4x1000");
        intervals.classify(SessionKind.QUALITY);
        return List.of(gym, intervals);
    }

    private WeekAtAGlance theWeek() {
        when(clock.today(ATHLETE)).thenReturn(WEDNESDAY);
        when(clock.zoneOf(ATHLETE)).thenReturn(ZoneId.of("Europe/Rome"));
        when(sessions.between(eq(ATHLETE), any(), any())).thenReturn(thursday());
        when(activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(eq(ATHLETE), any(), any()))
                .thenReturn(List.of());
        return planned.thisWeek(ATHLETE);
    }

    @Test
    @DisplayName("giovedì resta un giorno da fare: la corsa non è sbarrata, la palestra sì")
    void theDayIsStillAhead() {
        WeekAtAGlance.Day day = theWeek().days().stream()
                .filter(d -> d.day().equals(THURSDAY)).findFirst().orElseThrow();

        assertThat(day.state()).as("il giorno non è ancora arrivato").isEqualTo(WeekAtAGlance.State.AHEAD);
        assertThat(day.primary().name()).as("nel cerchio va quella da fare").isEqualTo("running");
        assertThat(day.primary().missed()).isFalse();
        assertThat(day.sports()).filteredOn(sport -> sport.name().equals("strength"))
                .extracting(WeekAtAGlance.Sport::missed).containsExactly(true);
    }

    @Test
    @DisplayName("il riquadro «In programma» non elenca la seduta saltata")
    void theDayCardListsOnlyWhatIsPlanned() {
        when(clock.today(ATHLETE)).thenReturn(WEDNESDAY);
        when(clock.zoneOf(ATHLETE)).thenReturn(ZoneId.of("Europe/Rome"));
        when(sessions.between(eq(ATHLETE), any(), any())).thenReturn(thursday());
        DayPlan card = new DayPlan(THURSDAY, planned.plannedBetween(ATHLETE, THURSDAY, THURSDAY));

        assertThat(card.sessions()).extracting(s -> s.sportSuffix()).containsExactly("running");
    }
}
