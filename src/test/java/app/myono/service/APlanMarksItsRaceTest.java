package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.MessageSource;

import app.myono.dto.RaceCourse;
import app.myono.dto.RaceBrief;
import app.myono.dto.AthleteEventView;
import app.myono.dto.AthleteNow;
import app.myono.model.CycleStatus;
import app.myono.model.EventKind;
import app.myono.model.MacroCycle;
import app.myono.model.PlanEvent;
import app.myono.model.PlanPurpose;
import app.myono.model.RaceGoal;
import app.myono.model.SportType;
import app.myono.repository.MacroCycleRepository;
import app.myono.repository.PlanEventRepository;

/**
 * Un piano con lo scopo «Gara» sta sul calendario con la sua gara; uno senza non segna niente.
 *
 * <p>La regola viene dal blocco di prima: <i>«quando creo un programma per una gara si deve
 * automaticamente creare la gara fissata in quel giorno, perche' ora un piano per una gara non genera
 * l'icona della stella in calendario ne' il promemoria in homepage»</i>. Dal 03/10 il piano si crea da
 * «Nuovo piano» ({@link PlanBookService#create}), e la regola resta: una gara nuova si segna con il nome
 * scritto (o quello del tipo di gara) e si collega; una gara gia' segnata si collega e non si segna una
 * seconda volta; e un piano si apre anche se la gara non si scrive.
 */
class APlanMarksItsRaceTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 3);

    private final MacroCycleRepository plans = mock(MacroCycleRepository.class);
    private final PlanEventRepository links = mock(PlanEventRepository.class);
    private final MacroCycleService cycles = mock(MacroCycleService.class);
    private final AthleteEventService events = mock(AthleteEventService.class);
    private final MessageSource messages = mock(MessageSource.class);
    private final PlanCalendar calendar = mock(PlanCalendar.class);
    private PlanBookService book;

    @BeforeEach
    void setUp() {
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.now(ATHLETE)).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), TODAY, LocalTime.NOON));
        when(cycles.isAvailable()).thenReturn(true);
        when(cycles.openBlock(any(), any(), any(), any(), any(), any(), any(), anyBoolean()))
                .thenAnswer(call -> Optional.of(new MacroCycle(ATHLETE, call.getArgument(1), TODAY,
                        call.getArgument(2))));
        when(plans.save(any())).thenAnswer(call -> call.getArgument(0));
        when(calendar.write(any(), any(), any())).thenReturn(new PlanCalendar.Written(0, 0));
        when(plans.findByUserIdAndStatusOrderByRaceOnAsc(ATHLETE, CycleStatus.ACTIVE)).thenReturn(List.of());
        when(plans.findByUserIdAndStatusAndGoalIsNotNull(ATHLETE, CycleStatus.ACTIVE)).thenReturn(Optional.empty());
        when(messages.getMessage(eq("programme.goal.marathon"), any(), any(), any())).thenReturn("Maratona");
        book = new PlanBookService(plans, links, cycles, mock(ProgrammeService.class), events,
                mock(PlannedSessionService.class), calendar, clock, messages, mock(app.myono.repository.MacroCycleCardRepository.class), mock(app.myono.repository.TrainingPlanRepository.class),
                mock(app.myono.service.TrainingPlanService.class), mock(app.myono.service.SessionLoads.class),
                mock(app.myono.repository.UserAccountRepository.class));
    }

    private static PlanBookService.Request race(UUID eventId, String name, LocalDate day, RaceGoal goal) {
        return new PlanBookService.Request(EnumSet.of(PlanPurpose.RACE), null, null, null, null, null,
                eventId, name, day, goal, (short) 5, null, null, false, Set.of(), PlanBookService.Choice.ASK);
    }

    @Test
    @DisplayName("una gara nuova si segna con il nome scritto, e si collega al piano")
    void aNewRaceIsMarkedWithItsName() {
        UUID marked = UUID.randomUUID();
        LocalDate day = TODAY.plusWeeks(10);
        when(events.markOnce(any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(Optional.of(marked));

        var outcome = book.create(ATHLETE, race(null, "Mezza di Firenze", day, RaceGoal.HALF_MARATHON));

        assertThat(outcome.created()).isTrue();
        verify(events).markOnce(ATHLETE, day, EventKind.RACE, "Mezza di Firenze", null, SportType.RUNNING,
                null, null);
        ArgumentCaptor<PlanEvent> link = ArgumentCaptor.forClass(PlanEvent.class);
        verify(links).save(link.capture());
        assertThat(link.getValue().getEventId()).isEqualTo(marked);
        assertThat(link.getValue().getCycleId()).isEqualTo(outcome.planId());
    }

    @Test
    @DisplayName("senza un nome la gara prende quello del tipo di gara: una data senza nome non si scrive")
    void withoutANameTheGoalNamesIt() {
        when(events.markOnce(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(Optional.of(UUID.randomUUID()));

        book.create(ATHLETE, race(null, "  ", TODAY.plusWeeks(16), RaceGoal.MARATHON));

        verify(events).markOnce(eq(ATHLETE), any(), eq(EventKind.RACE), eq("Maratona"), any(), any(), any(),
                any());
    }

    /** Davide, 29/12: <i>«sport, eventuale distanza, data, luogo … per il piano e per la card in app»</i>. */
    @Test
    @DisplayName("la gara di un piano porta in calendario il suo sport, dove si corre, quanto è lunga e i dettagli; senza un nome è la sua distanza")
    void whatWasSaidOfTheRaceIsOnItsDate() {
        UUID marked = UUID.randomUUID();
        when(events.markOnce(any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(Optional.of(marked));
        when(messages.getMessage(eq("race.card.name.trail"), any(), any(), any())).thenReturn("Gara trail");
        RaceCourse ten = new RaceCourse(BigDecimal.TEN, null, "Genova");
        book.create(ATHLETE, race(null, null, TODAY.plusWeeks(10), null).towards(new RaceBrief(SportType.RUNNING, null, ten, "Veloce")));
        verify(events).markOnce(any(), any(), any(), eq("10 km"), any(), eq(SportType.RUNNING), any(), any());
        verify(events).tell(ATHLETE, marked, SportType.RUNNING, ten, "Veloce");

        RaceCourse conero = new RaceCourse(new BigDecimal("21"), 900, "Sirolo");
        book.create(ATHLETE, race(null, null, TODAY.plusWeeks(10), null).towards(new RaceBrief(SportType.TRAIL, null, conero, null)));
        verify(events).markOnce(any(), any(), any(), eq("Gara trail"), any(), eq(SportType.TRAIL), any(), any());
        book.create(ATHLETE, race(null, "Hyrox Milano", TODAY.plusWeeks(16), RaceGoal.HYROX)
                .towards(new RaceBrief(SportType.HYROX, null, RaceCourse.NONE, null)));
        verify(events).markOnce(any(), any(), any(), eq("Hyrox Milano"), any(), eq(SportType.HYROX), any(), any());
    }

    @Test
    @DisplayName("il nome del piano non diventa il nome della gara: sono indipendenti")
    void thePlanNameIsNotTheRaceName() {
        when(events.markOnce(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(Optional.of(UUID.randomUUID()));

        book.create(ATHLETE, new PlanBookService.Request(EnumSet.of(PlanPurpose.RACE), "Primavera", null, null,
                null, null, null, null, TODAY.plusWeeks(16), RaceGoal.MARATHON, (short) 5, null, null, false,
                Set.of(), PlanBookService.Choice.ASK));

        verify(events).markOnce(eq(ATHLETE), any(), eq(EventKind.RACE), eq("Maratona"), any(), any(), any(),
                any());
    }

    @Test
    @DisplayName("una gara gia' segnata si collega, e non se ne segna una seconda")
    void aMarkedRaceIsLinkedNotMarkedAgain() {
        UUID race = UUID.randomUUID();
        LocalDate day = TODAY.plusWeeks(8);
        when(events.view(ATHLETE, race, TODAY)).thenReturn(Optional.of(new AthleteEventView(race, day,
                EventKind.RACE, "Hyrox Milano", null, SportType.RUNNING, 56, null, null, null, false)));

        var outcome = book.create(ATHLETE, race(race, null, null, RaceGoal.HYROX));

        assertThat(outcome.created()).isTrue();
        verify(cycles).openBlock(eq(ATHLETE), eq(RaceGoal.HYROX), eq(day), any(), any(), any(), any(),
                anyBoolean());
        verify(events, never()).markOnce(any(), any(), any(), any(), any(), any(), any(), any());
        ArgumentCaptor<PlanEvent> link = ArgumentCaptor.forClass(PlanEvent.class);
        verify(links).save(link.capture());
        assertThat(link.getValue().getEventId()).isEqualTo(race);
    }

    @Test
    @DisplayName("il piano si apre anche se la gara non si scrive")
    void thePlanOpensEvenIfTheRaceCannotBeWritten() {
        when(events.markOnce(any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(Optional.empty());

        var outcome = book.create(ATHLETE, race(null, "Gara", TODAY.plusWeeks(6), RaceGoal.HALF_MARATHON));

        assertThat(outcome.created()).isTrue();
        verify(links, never()).save(any());
    }

    @Test
    @DisplayName("un piano senza «Gara» non segna niente, e otto settimane finiscono di domenica")
    void aPlanWithoutARaceMarksNothing() {
        var outcome = book.create(ATHLETE, new PlanBookService.Request(
                EnumSet.of(PlanPurpose.ACTIVITY_RETURN), null, null, null, 8, null, null, null, null, null, null, null,
                null, false, Set.of(), PlanBookService.Choice.ASK));

        assertThat(outcome.created()).isTrue();
        ArgumentCaptor<MacroCycle> saved = ArgumentCaptor.forClass(MacroCycle.class);
        verify(plans).save(saved.capture());
        assertThat(saved.getValue().getRaceOn())
                .as("la settimana di oggi e' la prima: sabato 3 ottobre, e l'ottava finisce domenica 22 novembre")
                .isEqualTo(LocalDate.of(2026, 11, 22));
        assertThat(saved.getValue().isRaceBlock()).isFalse();
        verify(events, never()).markOnce(any(), any(), any(), any(), any(), any(), any(), any());
        verify(cycles, never()).openBlock(any(), any(), any(), any(), any(), any(), any(), anyBoolean());
    }

    @Test
    @DisplayName("nessuno scopo, due scopi, o una «Gara» senza giorno, si rifiutano con la frase")
    void whatIsMissingIsRefused() {
        assertThat(book.create(ATHLETE, new PlanBookService.Request(EnumSet.noneOf(PlanPurpose.class), null,
                null, null, 8, null, null, null, null, null, null, null, null, false, Set.of(),
                PlanBookService.Choice.ASK)).error()).isEqualTo("trainingPlan.error.purpose");
        assertThat(book.create(ATHLETE, new PlanBookService.Request(
                EnumSet.of(PlanPurpose.RACE, PlanPurpose.IMPROVE_SPORT), null, null, null, 8, null, null, null,
                TODAY.plusWeeks(8), null, null, null, null, false, Set.of(), PlanBookService.Choice.ASK)).error())
                .as("uno scopo solo: il modulo e' un menu a tendina, e due arrivano solo scritti a mano")
                .isEqualTo("trainingPlan.error.purpose");
        assertThat(book.create(ATHLETE, race(null, "Gara", null, RaceGoal.MARATHON)).error())
                .isEqualTo("trainingPlan.error.raceDate");
        assertThat(book.create(ATHLETE, race(null, "Gara", TODAY.minusDays(1), RaceGoal.MARATHON)).error())
                .as("una gara gia' passata non si prepara")
                .isEqualTo("trainingPlan.error.duration");
    }

    @Test
    @DisplayName("un piano verso una gara è del Pro (22/11, lotto 6; del Premium fino al 24/11): il Gratuito si ferma con la frase, prima di segnare niente")
    void aRacePlanIsPro() {
        book.setPlanFeatures(TestPlans.on(app.myono.model.PlanInForce.FREE));
        assertThat(book.create(ATHLETE, race(null, "Mezza di Firenze", TODAY.plusWeeks(10), RaceGoal.HALF_MARATHON))
                .error()).isEqualTo("plan.feature.racePlans");
        verify(events, never()).markOnce(any(), any(), any(), any(), any(), any(), any(), any());
        verify(links, never()).save(any());

        when(events.markOnce(any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(Optional.of(UUID.randomUUID()));
        for (app.myono.model.PlanInForce plan : TestPlans.FROM_PRO) {
            book.setPlanFeatures(TestPlans.on(plan));
            assertThat(book.create(ATHLETE, race(null, "Mezza di Firenze", TODAY.plusWeeks(10), RaceGoal.HALF_MARATHON))
                    .created()).as("%s", plan).isTrue();
        }
    }

    @Test
    @DisplayName("e un piano che non è verso una gara resta di tutti: il Gratuito non si ferma alla frase dei piani gara")
    void aPlanWithoutARaceIsForEveryone() {
        book.setPlanFeatures(TestPlans.on(app.myono.model.PlanInForce.FREE));
        assertThat(book.create(ATHLETE, new PlanBookService.Request(EnumSet.of(PlanPurpose.IMPROVE_SPORT), null,
                null, null, 8, null, null, null, null, null, null, null, null, false, Set.of(),
                PlanBookService.Choice.ASK)).error()).isNotEqualTo("plan.feature.racePlans");
    }
}
