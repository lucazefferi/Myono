package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.support.StaticMessageSource;

import app.hybrx.dto.AthleteNow;
import app.hybrx.model.EventKind;
import app.hybrx.model.MacroCycle;
import app.hybrx.model.PlanEvent;
import app.hybrx.model.PlanPurpose;
import app.hybrx.model.SportType;
import app.hybrx.repository.AthleteEventRepository;
import app.hybrx.repository.MacroCycleRepository;
import app.hybrx.repository.PlanEventRepository;
import app.hybrx.repository.PlannedSessionRepository;
import app.hybrx.repository.UserDisciplineRepository;

/**
 * <b>I test di un piano sono date «Test» del calendario</b> (Luca, 03/11: *«crea una card apposita in "in programma" [...] e
 * trattalo come fosse una gara»*; `docs/lavoro/SCHEDE-A-BLOCCHI.md` §3.4). Il piano le segna quando scrive le sue settimane e
 * le lega a sé; riscritto o chiuso, toglie quelle da oggi in poi che non hanno ancora un risultato.
 */
class APlanMarksItsTestsTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    /** Lunedì 2 novembre. */
    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 2);

    private final MacroCycleRepository plans = mock(MacroCycleRepository.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final org.springframework.context.MessageSource words = mock(org.springframework.context.MessageSource.class);
    private final PlanTests tests = mock(PlanTests.class);
    private final PlanCalendar calendar = new PlanCalendar(plans, new MacroCycleService(plans, clock, true),
            mock(PlannedSessionRepository.class), mock(PlannedSessionService.class), mock(UserDisciplineRepository.class),
            mock(app.hybrx.repository.MacroCycleDayRepository.class), mock(TrainingPlanService.class),
            new WeekAvailabilityService(mock(app.hybrx.repository.WeekAvailabilityRepository.class)), clock, words,
            mock(SessionLoads.class), mock(app.hybrx.repository.UserAccountRepository.class),
            mock(app.hybrx.repository.MacroCycleCardRepository.class), tests);

    /** Un piano di corsa da tre a settimana, quattro settimane: il test la prima e l'ultima. */
    private MacroCycle running() {
        when(clock.now(ATHLETE)).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), MONDAY, LocalTime.of(9, 0)));
        when(words.getMessage(any(String.class), any(), any(String.class), any(Locale.class)))
                .thenAnswer(call -> call.getArgument(0));
        MacroCycle plan = new MacroCycle(ATHLETE, null, MONDAY, MONDAY.plusWeeks(4).minusDays(1));
        plan.startFrom((short) 3, null, new BigDecimal("25"), (short) 300);
        plan.describe(Set.of(PlanPurpose.IMPROVE_SPORT), null, SportType.RUNNING, null);
        when(plans.findByIdAndUserId(plan.getId(), ATHLETE)).thenReturn(Optional.of(plan));
        return plan;
    }

    @Test
    @DisplayName("scrivendo le settimane, il piano segna come date i suoi test: la prima settimana e l'ultima")
    @SuppressWarnings("unchecked")
    void theTestsBecomeDates() {
        MacroCycle plan = running();

        calendar.write(ATHLETE, plan.getId(), Locale.ITALIAN);

        ArgumentCaptor<List<PlanTests.Test>> marked = ArgumentCaptor.forClass(List.class);
        verify(tests).mark(eq(ATHLETE), eq(plan.getId()), eq(MONDAY), marked.capture(), eq(Locale.ITALIAN));
        assertThat(marked.getValue()).hasSize(2).allSatisfy(test -> {
            assertThat(test.sport()).isEqualTo(SportType.RUNNING);
            assertThat(test.workout()).isEqualTo(PlanWriter.Workout.RUN_TEST);
            assertThat(test.note()).startsWith("planWorkout.run_test");
        });
        assertThat(marked.getValue().get(0).day()).isBefore(MONDAY.plusWeeks(1));
        assertThat(marked.getValue().get(1).day()).isAfterOrEqualTo(MONDAY.plusWeeks(3));
    }

    @Test
    @DisplayName("chiuso il piano, i suoi test da oggi in poi se ne vanno con le sedute")
    void closingForgetsTheTests() {
        MacroCycle plan = running();

        calendar.forgetTheRest(ATHLETE, plan.getId());

        verify(tests).forget(ATHLETE, plan.getId(), MONDAY);
    }

    @Test
    @DisplayName("una data per test, con il nome, la nota, la disciplina e i minuti, legata al piano; quelli passati no")
    void aTestIsADateOfThePlan() {
        AthleteEventService events = mock(AthleteEventService.class);
        AthleteEventRepository dates = mock(AthleteEventRepository.class);
        PlanEventRepository links = mock(PlanEventRepository.class);
        StaticMessageSource messages = new StaticMessageSource();
        messages.addMessage("planTest.title.run", Locale.ITALIAN, "Test dei {0} km");
        PlanTests real = new PlanTests(events, dates, links, messages);
        UUID plan = UUID.randomUUID();
        UUID date = UUID.randomUUID();
        when(events.markOnce(eq(ATHLETE), eq(MONDAY.plusWeeks(3)), eq(EventKind.TEST), eq("Test dei 5 km"),
                eq("Test · 5 km cronometrati"), eq(SportType.RUNNING), eq(null), eq((short) 40)))
                .thenReturn(Optional.of(date));

        real.mark(ATHLETE, plan, MONDAY.plusDays(1), List.of(
                new PlanTests.Test(MONDAY, SportType.RUNNING, PlanWriter.Workout.RUN_TEST, List.of(5),
                        "Test · 5 km cronometrati", 40),
                new PlanTests.Test(MONDAY.plusWeeks(3), SportType.RUNNING, PlanWriter.Workout.RUN_TEST, List.of(5),
                        "Test · 5 km cronometrati", 40)), Locale.ITALIAN);

        verify(dates).forgetPlanTestsFrom(ATHLETE, plan, MONDAY.plusDays(1));
        verify(events, never()).markOnce(eq(ATHLETE), eq(MONDAY), any(), any(), any(), any(), any(), any());
        ArgumentCaptor<PlanEvent> link = ArgumentCaptor.forClass(PlanEvent.class);
        verify(links).save(link.capture());
        assertThat(link.getValue().getEventId()).isEqualTo(date);
        assertThat(link.getValue().getCycleId()).isEqualTo(plan);
    }
}
