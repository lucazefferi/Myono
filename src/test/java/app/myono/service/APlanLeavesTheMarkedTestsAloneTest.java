package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.myono.dto.AthleteNow;
import app.myono.model.EventKind;
import app.myono.model.MacroCycle;
import app.myono.model.PlanPurpose;
import app.myono.model.PlannedSession;
import app.myono.model.SportType;
import app.myono.repository.MacroCycleRepository;
import app.myono.repository.PlannedSessionRepository;
import app.myono.repository.UserDisciplineRepository;

/**
 * Un test vale come la seduta del suo giorno (05/11, Luca: «I test adesso devono essere trattati come un allenamento. Quindi
 * non esiste che nel calendario lui mi metta allo stesso giorno un allenamento e un test»). Sul banco un «Test dei 5 km»
 * segnato a mano lunedì 23/11 aveva accanto le ripetute del piano nuovo: il piano guardava solo le sedute degli altri, non le
 * date. Ora un test o una gara che non sono del piano tengono libero il loro giorno, e un test della disciplina del piano conta
 * come una sua seduta e come il suo test di quella settimana.
 */
class APlanLeavesTheMarkedTestsAloneTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    /** Lunedì 2 novembre. */
    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 2);
    private static final LocalDate RUN_TEST = MONDAY.plusDays(2);
    private static final LocalDate SWIM_TEST = MONDAY.plusDays(10);
    private static final LocalDate RACE = MONDAY.plusDays(12);

    private final MacroCycleRepository plans = mock(MacroCycleRepository.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final org.springframework.context.MessageSource words = mock(org.springframework.context.MessageSource.class);
    private final PlanTests tests = mock(PlanTests.class);
    private final PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
    private final PlanCalendar calendar = new PlanCalendar(plans, new MacroCycleService(plans, clock, true),
            sessions, mock(PlannedSessionService.class), mock(UserDisciplineRepository.class),
            mock(app.myono.repository.MacroCycleDayRepository.class), mock(TrainingPlanService.class),
            new WeekAvailabilityService(mock(app.myono.repository.WeekAvailabilityRepository.class)), clock, words,
            mock(SessionLoads.class), mock(app.myono.repository.UserAccountRepository.class),
            mock(app.myono.repository.MacroCycleCardRepository.class), tests);

    @Test
    @DisplayName("niente sui giorni di un test o di una gara segnati; il test di corsa conta come seduta e come test")
    @SuppressWarnings("unchecked")
    void theMarkedDaysStayFree() {
        when(clock.now(ATHLETE)).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), MONDAY, LocalTime.of(9, 0)));
        when(words.getMessage(any(String.class), any(), any(String.class), any(Locale.class)))
                .thenAnswer(call -> call.getArgument(0));
        MacroCycle plan = new MacroCycle(ATHLETE, null, MONDAY, MONDAY.plusWeeks(4).minusDays(1));
        plan.startFrom((short) 3, null, new BigDecimal("25"), (short) 300);
        plan.describe(Set.of(PlanPurpose.IMPROVE_SPORT), null, SportType.RUNNING, null);
        when(plans.findByIdAndUserId(plan.getId(), ATHLETE)).thenReturn(Optional.of(plan));
        when(tests.ofOthers(eq(ATHLETE), eq(plan.getId()), eq(MONDAY), any())).thenReturn(List.of(
                new PlanTests.Marked(RUN_TEST, EventKind.TEST, SportType.RUNNING),
                new PlanTests.Marked(SWIM_TEST, EventKind.TEST, SportType.SWIMMING),
                new PlanTests.Marked(RACE, EventKind.RACE, null)));

        calendar.write(ATHLETE, plan.getId(), Locale.ITALIAN);

        ArgumentCaptor<Iterable<PlannedSession>> saved = ArgumentCaptor.forClass(Iterable.class);
        verify(sessions).saveAll(saved.capture());
        List<PlannedSession> rows = new ArrayList<>();
        saved.getValue().forEach(rows::add);
        assertThat(rows).extracting(PlannedSession::getPlannedOn).doesNotContain(RUN_TEST, SWIM_TEST, RACE);
        assertThat(rows.stream().filter(row -> row.getPlannedOn().isBefore(MONDAY.plusWeeks(1))))
                .as("la prima settimana: il test segnato e due sedute del piano").hasSize(2);

        ArgumentCaptor<List<PlanTests.Test>> written = ArgumentCaptor.forClass(List.class);
        verify(tests).mark(eq(ATHLETE), eq(plan.getId()), eq(MONDAY), written.capture(), eq(Locale.ITALIAN));
        assertThat(written.getValue()).as("il test della prima settimana c'è già: il piano non ne scrive un altro")
                .noneMatch(test -> test.day().isBefore(MONDAY.plusWeeks(1)));
    }
}
