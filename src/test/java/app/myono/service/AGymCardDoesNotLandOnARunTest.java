package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.myono.model.PlannedSession;
import app.myono.model.SportType;
import app.myono.dto.AthleteNow;
import app.myono.dto.TrainingPlanView;
import app.myono.model.MacroCycle;
import app.myono.model.MacroCycleDay;
import app.myono.repository.MacroCycleDayRepository;
import app.myono.repository.MacroCycleRepository;
import app.myono.repository.UserDisciplineRepository;
import app.myono.repository.PlannedSessionRepository;

/**
 * Le schede della creazione guidata messe in calendario («Mettile in calendario») non vanno sopra un'altra seduta (30/10).
 * Luca, con corsa e palestra negli stessi giorni: *«non voglio più allenamenti nello stesso giorno»*. Fino a qui la scheda
 * saltava solo un giorno che aveva già una palestra, e finiva sopra la corsa di un piano.
 *
 * <p>Dal 31/10 le schede vanno in calendario con un piano di schede (*«Il piano palestra non appare quindi non posso
 * cancellarlo»*): la regola è quella del piano di schede ({@link PlanCalendar#writeSchedules}), e la prova la guarda lì.
 */
class AGymCardDoesNotLandOnARunTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    /** Lunedì 9 novembre. */
    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 9);

    private final PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
    private final MacroCycleDayRepository days = mock(MacroCycleDayRepository.class);
    private final TrainingPlanService cards = mock(TrainingPlanService.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final PlanCalendar calendar = new PlanCalendar(mock(MacroCycleRepository.class), mock(MacroCycleService.class),
            sessions, mock(PlannedSessionService.class), mock(UserDisciplineRepository.class), days, cards,
            new WeekAvailabilityService(mock(app.myono.repository.WeekAvailabilityRepository.class)), clock,
            mock(org.springframework.context.MessageSource.class), mock(SessionLoads.class), mock(app.myono.repository.UserAccountRepository.class),
                mock(app.myono.repository.MacroCycleCardRepository.class), mock(PlanTests.class));

    @Test
    @DisplayName("martedì c'è la corsa del piano: la scheda del martedì salta quel giorno, quella del sabato no")
    void theRunKeepsItsDay() {
        when(clock.now(ATHLETE)).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), MONDAY, LocalTime.of(9, 0)));
        MacroCycle plan = MacroCycle.ofSchedules(ATHLETE, MONDAY, MONDAY.plusDays(6), false, false);
        TrainingPlanView card = new TrainingPlanView(UUID.randomUUID(), "Spinta", null, List.of(), 0, SportType.STRENGTH,
                List.of());
        when(cards.library(ATHLETE)).thenReturn(List.of(card));
        when(days.week(ATHLETE, plan.getId())).thenReturn(List.of(
                new MacroCycleDay(ATHLETE, plan.getId(), DayOfWeek.TUESDAY, 1, card.id()),
                new MacroCycleDay(ATHLETE, plan.getId(), DayOfWeek.SATURDAY, 1, card.id())));
        PlannedSession run = new PlannedSession(ATHLETE);
        run.describe(SportType.RUNNING, MONDAY.plusDays(1), null, new BigDecimal("8"), null, null, null);
        run.writtenBy(UUID.randomUUID());
        when(sessions.between(eq(ATHLETE), any(), any())).thenReturn(List.of(run));

        PlanCalendar.ScheduleWritten written = calendar.writeSchedules(ATHLETE, plan, Locale.ITALIAN);

        assertThat(written.written()).isEqualTo(1);
        assertThat(written.busy()).isEqualTo(1);
        assertThat(saved()).extracting(PlannedSession::getPlannedOn).containsExactly(MONDAY.plusDays(5));
    }

    @SuppressWarnings("unchecked")
    private List<PlannedSession> saved() {
        ArgumentCaptor<Iterable<PlannedSession>> rows = ArgumentCaptor.forClass(Iterable.class);
        verify(sessions).saveAll(rows.capture());
        List<PlannedSession> all = new ArrayList<>();
        rows.getValue().forEach(all::add);
        return all;
    }
}
