package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ui.ExtendedModelMap;

import app.myono.model.CycleStatus;
import app.myono.model.MacroCycle;
import app.myono.model.MacroCycleCard;
import app.myono.model.PlanPurpose;
import app.myono.model.Role;
import app.myono.model.SportType;
import app.myono.model.TrainingPlan;
import app.myono.repository.MacroCycleCardRepository;
import app.myono.repository.MacroCycleRepository;
import app.myono.repository.TrainingPlanRepository;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteEventService;
import app.myono.service.PlanBookService;
import app.myono.service.PlanCalendar;
import app.myono.service.PlannedSessionService;
import app.myono.service.ProgrammeService;

/**
 * <b>«Mettila anche in calendario anche in guidata»</b> (Luca, 03/11; DA-FARE §65, una strada sola). Le schede della
 * creazione guidata non fanno più un piano di schede: prendono le palestre del piano dell'atleta che ha la palestra, come
 * le schede scelte dall'atleta ({@link PlanBookService#takeTheGymDays}); senza un piano così, «Nuovo piano» si apre con la palestra e
 * loro già scelte ({@code ANewPlanAsksWhyAndWhenTest}).
 */
class TheGuidedCardsGoToThePlanTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 3);

    private final MacroCycleRepository plans = mock(MacroCycleRepository.class);
    private final MacroCycleCardRepository planCards = mock(MacroCycleCardRepository.class);
    private final TrainingPlanRepository schedules = mock(TrainingPlanRepository.class);
    private final PlanCalendar calendar = mock(PlanCalendar.class);
    private final PlanBookService book = new PlanBookService(plans, mock(app.myono.repository.PlanEventRepository.class),
            mock(app.myono.service.MacroCycleService.class), mock(ProgrammeService.class), mock(AthleteEventService.class),
            mock(PlannedSessionService.class), calendar, mock(app.myono.service.AthleteClock.class),
            mock(org.springframework.context.MessageSource.class), planCards, schedules,
            mock(app.myono.service.TrainingPlanService.class), mock(app.myono.service.SessionLoads.class),
            mock(app.myono.repository.UserAccountRepository.class));

    /** Un piano aperto scritto da Myono: palestra due volte a settimana, o corsa. */
    private static MacroCycle plan(String title, SportType discipline, LocalDate start) {
        MacroCycle plan = new MacroCycle(ATHLETE, null, start, start.plusWeeks(8));
        plan.describe(Set.of(PlanPurpose.IMPROVE_SPORT), title, discipline, null);
        plan.startFrom((short) 2, null, null, null);
        return plan;
    }

    private void cardsOfTheAthlete(TrainingPlan... cards) {
        when(schedules.findByUserIdAndIdIn(eq(ATHLETE), anyCollection())).thenAnswer(call -> {
            java.util.Collection<UUID> ids = call.getArgument(1);
            return List.of(cards).stream().filter(card -> ids.contains(card.getId())).toList();
        });
    }

    @Test
    @DisplayName("le schede nuove prendono le palestre del piano con la palestra, al posto delle sue, scritte da Myono")
    void theCardsTakeTheGymDaysOfThePlan() {
        MacroCycle running = plan("Corsa", SportType.RUNNING, TODAY.minusWeeks(3));
        MacroCycle older = plan("Forza di prima", SportType.STRENGTH, TODAY.minusWeeks(6));
        MacroCycle gym = plan("Forza e corsa", SportType.STRENGTH, TODAY.minusWeeks(1));
        when(plans.findByUserIdAndStatusOrderByRaceOnAsc(ATHLETE, CycleStatus.ACTIVE))
                .thenReturn(List.of(running, older, gym));
        List<MacroCycleCard> before = List.of(new MacroCycleCard(ATHLETE, gym.getId(), UUID.randomUUID(), 0, false));
        when(planCards.ofPlan(ATHLETE, gym.getId())).thenReturn(before);
        when(calendar.write(eq(ATHLETE), eq(gym.getId()), any())).thenReturn(new PlanCalendar.Written(6, 0, 0));
        TrainingPlan push = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Spinta");
        TrainingPlan pull = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Trazione");
        TrainingPlan run = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Ripetute", SportType.RUNNING);
        cardsOfTheAthlete(push, pull, run);
        UUID notMine = UUID.randomUUID();

        PlanBookService.GymDaysTaken taken = book.takeTheGymDays(ATHLETE,
                List.of(push.getId(), notMine, run.getId(), pull.getId())).orElseThrow();

        assertThat(taken.planId()).as("il più recente con la palestra").isEqualTo(gym.getId());
        assertThat(taken.title()).isEqualTo("Forza e corsa");
        assertThat(taken.written()).isEqualTo(6);
        verify(planCards).deleteAll(before);
        ArgumentCaptor<MacroCycleCard> saved = ArgumentCaptor.forClass(MacroCycleCard.class);
        verify(planCards, org.mockito.Mockito.times(2)).save(saved.capture());
        assertThat(saved.getAllValues()).extracting(MacroCycleCard::getPlanId)
                .as("solo le sue schede di palestra, nell'ordine dei giorni").containsExactly(push.getId(), pull.getId());
        assertThat(saved.getAllValues()).allMatch(MacroCycleCard::isMyonoWrote);
        verify(calendar).write(eq(ATHLETE), eq(gym.getId()), any());
    }

    @Test
    @DisplayName("più schede del doppio delle palestre: le prime, settimana A e B; senza un piano con la palestra, niente")
    void atMostTwiceTheGymDaysAndNothingWithoutAPlan() {
        MacroCycle gym = plan("Forza", SportType.STRENGTH, TODAY.minusWeeks(1));
        when(plans.findByUserIdAndStatusOrderByRaceOnAsc(ATHLETE, CycleStatus.ACTIVE)).thenReturn(List.of(gym));
        when(calendar.write(any(), any(), any())).thenReturn(new PlanCalendar.Written(8, 0, 0));
        TrainingPlan[] five = new TrainingPlan[5];
        for (int i = 0; i < five.length; i++) {
            five[i] = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Scheda " + i);
        }
        cardsOfTheAthlete(five);

        book.takeTheGymDays(ATHLETE, List.of(five).stream().map(TrainingPlan::getId).toList());

        verify(planCards, org.mockito.Mockito.times(4)).save(any());

        when(plans.findByUserIdAndStatusOrderByRaceOnAsc(ATHLETE, CycleStatus.ACTIVE))
                .thenReturn(List.of(plan("Corsa", SportType.RUNNING, TODAY)));
        org.mockito.Mockito.clearInvocations(planCards, calendar);
        assertThat(book.takeTheGymDays(ATHLETE, List.of(five[0].getId()))).isEmpty();
        assertThat(book.planWithGymTitle(ATHLETE, Locale.ITALIAN)).isEmpty();
        verify(planCards, never()).deleteAll(any());
        verify(calendar, never()).write(any(), any(), any());
    }
}
