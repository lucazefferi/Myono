package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;

import app.hybrx.model.MacroCycle;
import app.hybrx.model.MacroCycleCard;
import app.hybrx.model.PlannedSession;
import app.hybrx.model.SportType;
import app.hybrx.model.TrainingPlan;
import app.hybrx.repository.ActivityRepository;
import app.hybrx.repository.MacroCycleCardRepository;
import app.hybrx.repository.PlannedSessionRepository;
import app.hybrx.repository.TrainingPlanRepository;

/**
 * <b>Una palestra aggiunta fuori dal piano prende la prossima scheda dell'atleta</b> (Luca, 08/11: <i>«Palestra aggiunta
 * prende prossima seduta ora»</i>). Il 07/11 la palestra aggiunta dal coach, al posto del test di forza, era nata con «Scheda:
 * Nessuna» (DECISIONI 2026-11-07 (15)): ora prende, nell'ordine del piano, la scheda dopo quella dell'ultima palestra.
 */
class AnAddedGymTakesTheNextCardTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 9);
    private final UUID planId = UUID.randomUUID();
    private final UUID dayA = UUID.randomUUID();
    private final UUID dayB = UUID.randomUUID();
    private final UUID dayC = UUID.randomUUID();
    private final UUID testCard = UUID.randomUUID();
    private PlannedSessionRepository sessions;
    private MacroCycleService cycles;
    private NextCard next;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        sessions = mock(PlannedSessionRepository.class);
        cycles = mock(MacroCycleService.class);
        MacroCycle plan = mock(MacroCycle.class);
        when(plan.getId()).thenReturn(planId);
        when(cycles.current(ATHLETE)).thenReturn(Optional.of(plan));
        MacroCycleCardRepository planCards = mock(MacroCycleCardRepository.class);
        when(planCards.ofPlan(ATHLETE, planId)).thenReturn(List.of(new MacroCycleCard(ATHLETE, planId, testCard, 0, false),
                new MacroCycleCard(ATHLETE, planId, dayA, 1, false), new MacroCycleCard(ATHLETE, planId, dayB, 2, false),
                new MacroCycleCard(ATHLETE, planId, dayC, 3, false)));
        TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
        when(plans.findByUserIdAndIdIn(eq(ATHLETE), any())).thenReturn(List.of(
                new TrainingPlan(dayA, ATHLETE, "Giorno A", SportType.STRENGTH),
                new TrainingPlan(dayB, ATHLETE, "Giorno B", SportType.STRENGTH),
                new TrainingPlan(dayC, ATHLETE, "Giorno C", SportType.STRENGTH)));
        StrengthTestCard test = mock(StrengthTestCard.class);
        when(test.existing(ATHLETE)).thenReturn(Optional.of(testCard));
        ObjectProvider<StrengthTestCard> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(test);
        next = new NextCard(cycles, planCards, sessions, plans, provider);
    }

    private static PlannedSession gym(LocalDate day, UUID card) {
        PlannedSession session = new PlannedSession(ATHLETE);
        session.describe(SportType.STRENGTH, day, null, null, null, card, "palestra");
        return session;
    }

    private void before(PlannedSession... earlier) {
        when(sessions.between(eq(ATHLETE), any(), eq(MONDAY.minusDays(1)))).thenReturn(List.of(earlier));
    }

    @Test
    @DisplayName("dopo il Giorno A il Giorno B; dopo l'ultima, la prima; senza palestre prima, la prima; mai la scheda del test")
    void theNextInThePlansOrder() {
        before(gym(MONDAY.minusDays(6), dayC), gym(MONDAY.minusDays(3), dayA));
        assertThat(next.forGymOn(ATHLETE, MONDAY)).contains(new NextCard.Card(dayB, "Giorno B"));

        before(gym(MONDAY.minusDays(2), dayC));
        assertThat(next.forGymOn(ATHLETE, MONDAY)).as("in fondo alla fila si ricomincia").map(NextCard.Card::id).contains(dayA);

        before(gym(MONDAY.minusDays(2), testCard));
        assertThat(next.forGymOn(ATHLETE, MONDAY)).as("il test non è una palestra del piano").map(NextCard.Card::id)
                .contains(dayA);

        when(cycles.current(ATHLETE)).thenReturn(Optional.empty());
        assertThat(next.forGymOn(ATHLETE, MONDAY)).as("senza un piano aperto, nessuna").isEmpty();
    }

    @Test
    @DisplayName("la palestra che il coach aggiunge nasce con la scheda; una corsa no")
    void theCoachsGymIsWrittenWithIt() {
        before(gym(MONDAY.minusDays(3), dayA));
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(ATHLETE)).thenReturn(MONDAY.minusDays(1));
        PlannedSessionService planned = new PlannedSessionService(sessions, mock(ActivityRepository.class),
                mock(TrainingPlanService.class), clock, mock(DashboardService.class),
                mock(MemoryService.class));
        planned.setNextCard(next);

        assertThat(planned.adopt(ATHLETE, SportType.STRENGTH, MONDAY, null, null, null, null)).isNull();
        assertThat(planned.adopt(ATHLETE, SportType.RUNNING, MONDAY, null, null, (short) 40, null)).isNull();

        ArgumentCaptor<PlannedSession> saved = ArgumentCaptor.forClass(PlannedSession.class);
        verify(sessions, org.mockito.Mockito.times(2)).save(saved.capture());
        assertThat(saved.getAllValues().get(0).getPlanId()).isEqualTo(dayB);
        assertThat(saved.getAllValues().get(1).getPlanId()).isNull();
    }
}
