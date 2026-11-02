package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.MessageSource;

import app.hybrx.dto.AthleteNow;
import app.hybrx.model.PlanPurpose;
import app.hybrx.model.RaceGoal;
import app.hybrx.repository.MacroCycleRepository;
import app.hybrx.repository.PlanEventRepository;
import app.hybrx.service.AthleteClock;
import app.hybrx.service.AthleteEventService;
import app.hybrx.service.MacroCycleService;
import app.hybrx.service.PlanBookService;
import app.hybrx.service.PlannedSessionService;
import app.hybrx.service.ProgrammeService;

/**
 * L'id della gara che arriva dal modulo del piano vale solo se la gara è dell'atleta.
 *
 * <p>{@code eventId} arrivava dalla richiesta e finiva nel blocco così com'era, mentre il ramo
 * gemello creava l'evento sotto l'atleta della sessione: scrittura cross-tenant reale. Audit di
 * sicurezza di settembre 2026, B-1. Dal 03/10 il modulo è «Nuovo piano» ({@code POST /piani}) e la
 * regola sta in {@link PlanBookService#create}: l'id si risolve con l'atleta dentro alla query
 * ({@code AthleteEventService.view}), e uno che non torna rifiuta il piano prima di aprire o legare
 * qualunque cosa.
 *
 * <p>A runtime, con i collaboratori finti: la proprietà è che niente si apra e niente si leghi.
 */
class TheRaceIdFromTheFormIsTheAthletesTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 3);

    @Test
    @DisplayName("una gara di un altro atleta rifiuta il piano, e niente si apre o si lega")
    void theEventIsResolvedWithTheOwner() {
        UUID somebodyElses = UUID.randomUUID();
        AthleteEventService events = mock(AthleteEventService.class);
        when(events.view(eq(ATHLETE), eq(somebodyElses), any())).thenReturn(Optional.empty());
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.now(ATHLETE)).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), TODAY, LocalTime.NOON));
        MacroCycleService cycles = mock(MacroCycleService.class);
        when(cycles.isAvailable()).thenReturn(true);
        MacroCycleRepository plans = mock(MacroCycleRepository.class);
        PlanEventRepository links = mock(PlanEventRepository.class);
        PlanBookService book = new PlanBookService(plans, links, cycles, mock(ProgrammeService.class), events,
                mock(PlannedSessionService.class), mock(app.hybrx.service.PlanCalendar.class), clock,
                mock(MessageSource.class), mock(app.hybrx.repository.MacroCycleCardRepository.class), mock(app.hybrx.repository.TrainingPlanRepository.class),
                mock(app.hybrx.service.TrainingPlanService.class), mock(app.hybrx.service.SessionLoads.class),
                mock(app.hybrx.repository.UserAccountRepository.class));

        var outcome = book.create(ATHLETE, new PlanBookService.Request(EnumSet.of(PlanPurpose.RACE), null,
                null, null, null, null, somebodyElses, null, null, RaceGoal.MARATHON, (short) 5, null, null,
                false, Set.of(), PlanBookService.Choice.ASK));

        assertThat(outcome.created()).isFalse();
        assertThat(outcome.error()).isEqualTo("trainingPlan.error.event");
        verify(events).view(eq(ATHLETE), eq(somebodyElses), any());
        verify(cycles, never()).openBlock(any(), any(), any(), any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean());
        verify(events, never()).markOnce(any(), any(), any(), any(), any(), any(), any(), any());
        verifyNoInteractions(links);
    }
}
