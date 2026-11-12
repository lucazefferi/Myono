package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.myono.dto.AthleteNow;
import app.myono.dto.PlanWishes;
import app.myono.model.CycleStatus;
import app.myono.model.MacroCycle;
import app.myono.model.PlannedSession;
import app.myono.model.RaceGoal;
import app.myono.model.SportType;
import app.myono.repository.MacroCycleRepository;
import app.myono.repository.PlannedSessionRepository;
import app.myono.repository.UserDisciplineRepository;

/**
 * Nei blocchi verso una gara anche la seduta dura spostata da un giorno occupato, e il test d'inizio, stanno fuori dai giorni
 * che l'atleta ha voluto senza sedute dure (05/11, Luca: «Risolvi anche blocchi di Gara»). Fino ad allora il riquadro di
 * «Nuovo piano» decideva le settimane del blocco ({@code ProgrammeWriter.wished}), ma una dura che cadeva su un giorno già di
 * un altro piano andava nel giorno libero più vicino: la maratona ha le ripetute il giovedì, con il giovedì occupato andavano
 * il mercoledì, proprio il giorno detto «niente di duro».
 */
class ARaceBlockMovesAroundTheEasyDaysTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate MONDAY = LocalDate.of(2026, 9, 14);

    private final MacroCycleRepository cycles = mock(MacroCycleRepository.class);
    private final PlannedSessionRepository agenda = mock(PlannedSessionRepository.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final org.springframework.context.MessageSource words = mock(org.springframework.context.MessageSource.class);
    private final PlanCalendar calendar = new PlanCalendar(cycles, new MacroCycleService(cycles, clock, true), agenda,
            mock(PlannedSessionService.class), mock(UserDisciplineRepository.class),
            mock(app.myono.repository.MacroCycleDayRepository.class), mock(TrainingPlanService.class),
            new WeekAvailabilityService(mock(app.myono.repository.WeekAvailabilityRepository.class)), clock, words,
            mock(SessionLoads.class), mock(app.myono.repository.UserAccountRepository.class),
            mock(app.myono.repository.MacroCycleCardRepository.class), mock(PlanTests.class));

    @Test
    @DisplayName("la maratona con i giovedì di un altro piano e il mercoledì senza dure: le ripetute non vanno il mercoledì")
    @SuppressWarnings("unchecked")
    void notOnTheEasyDay() {
        MacroCycle cycle = new MacroCycle(ATHLETE, RaceGoal.MARATHON, MONDAY, MONDAY.plusWeeks(11).plusDays(6));
        cycle.startFrom((short) 5, null, new BigDecimal("40"), (short) 270);
        cycle.setWishes(new PlanWishes(Set.of(), Map.of(), EnumSet.of(DayOfWeek.WEDNESDAY, DayOfWeek.MONDAY)));
        when(cycles.findByUserIdAndStatusAndGoalIsNotNull(ATHLETE, CycleStatus.ACTIVE)).thenReturn(Optional.of(cycle));
        when(cycles.findByIdAndUserId(cycle.getId(), ATHLETE)).thenReturn(Optional.of(cycle));
        when(clock.now(ATHLETE)).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), MONDAY, LocalTime.of(9, 0)));
        when(words.getMessage(any(String.class), any(), any(String.class), any(Locale.class)))
                .thenAnswer(call -> call.getArgument(0));
        UUID otherPlan = UUID.randomUUID();
        List<PlannedSession> thursdays = new ArrayList<>();
        for (LocalDate thursday = MONDAY.plusDays(3); thursday.isBefore(MONDAY.plusWeeks(12));
                thursday = thursday.plusWeeks(1)) {
            PlannedSession theirs = new PlannedSession(ATHLETE);
            theirs.describe(SportType.STRENGTH, thursday, null, null, null, null, "Palestra");
            theirs.writtenBy(otherPlan);
            thursdays.add(theirs);
        }
        when(agenda.between(eq(ATHLETE), any(), any())).thenReturn(thursdays);

        calendar.writeTheBlock(ATHLETE, Locale.ITALIAN);

        ArgumentCaptor<Iterable<PlannedSession>> saved = ArgumentCaptor.forClass(Iterable.class);
        verify(agenda, atLeastOnce()).saveAll(saved.capture());
        List<PlannedSession> rows = new ArrayList<>();
        saved.getValue().forEach(rows::add);
        assertThat(rows).isNotEmpty();
        assertThat(rows).allSatisfy(row -> {
            boolean hard = row.getSessionKind() != null && ProgrammeWriter.hard(row.getSessionKind());
            boolean gentleDay = row.getPlannedOn().getDayOfWeek() == DayOfWeek.WEDNESDAY
                    || row.getPlannedOn().getDayOfWeek() == DayOfWeek.MONDAY;
            assertThat(hard && gentleDay).as(row.getSessionKind() + " il " + row.getPlannedOn()).isFalse();
        });
        assertThat(rows).as("niente sui giovedì dell'altro piano")
                .noneMatch(row -> row.getPlannedOn().getDayOfWeek() == DayOfWeek.THURSDAY);
    }
}
