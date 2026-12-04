package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.PlannedSessionView;
import app.myono.model.PlannedStatus;
import app.myono.model.Role;
import app.myono.model.SportType;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteEventService;
import app.myono.service.PlannedSessionService;
import app.myono.service.ProgrammeService;
import app.myono.service.TrainingPlanService;

/**
 * <b>Ogni seduta da fare si inizia dalla sua carta, anche quella di un altro giorno</b> (06/11, Davide: «Le attività
 * programmate devono avere bottone per avviare direttamente la scheda relativa, per corsa ecc apre l'esecuzione della corsa
 * se corsa normale e ripetute se ripetute»).
 *
 * <p>Il controller vero: la seduta passa a oggi dal servizio, il test la segue, e poi si va dove si comincia - con una
 * scheda all'«Esegui» della scheda (che sceglie le ripetute dal vivo o il tracker), senza alla corsa dal vivo con il
 * bersaglio della seduta, o a «Scegli la scheda» del suo sport. Il servizio che la sposta lo prova
 * {@code TheSessionStartsTodayIT}.
 */
class EveryPlannedSessionStartsTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 30);

    private final PlannedSessionService planned = mock(PlannedSessionService.class);
    private final AthleteEventService events = mock(AthleteEventService.class);
    private PlannedSessionController controller;

    @BeforeEach
    void theController() {
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(ATHLETE, "a@b.c", "A", Role.USER));
        controller = new PlannedSessionController(planned, mock(TrainingPlanService.class), events,
                mock(ProgrammeService.class), current, mock(app.myono.service.AdaptedWeekService.class),
                PlannedSessionTestAthlete.today(), mock(app.myono.service.WeekAvailabilityService.class));
    }

    private static PlannedSessionView run(UUID id) {
        return new PlannedSessionView(id, SportType.RUNNING, TODAY, null, new BigDecimal("10.0"), null, null, null,
                null, PlannedStatus.PLANNED, null, null);
    }

    @Test
    @DisplayName("«Ho deciso di farlo un altro giorno» sulla Home: la data «Test» del giorno di prima segue la seduta")
    void aSessionMovedFromTheHomeTakesItsTest() {
        UUID session = UUID.randomUUID();
        PlannedSessionService.Moved move = new PlannedSessionService.Moved(session, SportType.STRENGTH, TODAY.minusDays(1),
                TODAY.plusDays(1));
        when(planned.asMove(ATHLETE, session, TODAY.plusDays(1))).thenReturn(Optional.of(move));
        when(planned.explainSkip(ATHLETE, session, app.myono.model.SkipReason.MOVED, null, TODAY.plusDays(1))).thenReturn(true);

        controller.explainSkip(session, "MOVED", null, TODAY.plusDays(1), new RedirectAttributesModelMap());

        verify(events).testsFollow(ATHLETE, List.of(move), List.of(session));
    }

    @Test
    @DisplayName("uno spostamento rifiutato non sposta il test, e un imprevisto nemmeno")
    void aRefusedMoveLeavesTheTest() {
        UUID session = UUID.randomUUID();
        when(planned.asMove(any(), any(), any())).thenReturn(Optional.of(
                new PlannedSessionService.Moved(session, SportType.STRENGTH, TODAY.minusDays(1), TODAY.minusDays(5))));

        controller.explainSkip(session, "MOVED", null, TODAY.minusDays(5), new RedirectAttributesModelMap());
        controller.explainSkip(session, "UNEXPECTED", null, null, new RedirectAttributesModelMap());

        verify(events, never()).testsFollow(eq(ATHLETE), any(), any());
    }

    @Test
    @DisplayName("con una scheda: la seduta passa a oggi, il test la segue, e si va all'«Esegui» della scheda")
    void aSessionWithItsPlanIsExecuted() {
        UUID session = UUID.randomUUID();
        UUID plan = UUID.randomUUID();
        List<PlannedSessionService.Moved> moves = List.of(
                new PlannedSessionService.Moved(session, SportType.STRENGTH, TODAY.plusDays(2), TODAY));
        when(planned.bringToToday(ATHLETE, session, TODAY)).thenReturn(Optional.of(new PlannedSessionService.ToStart(
                session, plan, SportType.STRENGTH, new PlannedSessionService.Rearranged(1, null, List.of(session), moves))));

        assertThat(controller.start(session, "home", new RedirectAttributesModelMap()))
                .isEqualTo("forward:/plans/" + plan + "/execute");
        verify(events).testsFollow(ATHLETE, moves, List.of(session));
    }

    /**
     * Luca, 04/12: «ogni tipo di allenamento che mette a piani deve avere una controparte eseguibile live, se non c'è la crea
     * per l'occasione». Una seduta del piano senza scheda che diventa blocchi - le ripetute, la soglia, un test - ne riceve una
     * adesso, e si esegue come «Esegui»; una che non lo diventa va dove andava.
     */
    @Test
    @DisplayName("una seduta del piano senza scheda la riceve adesso, e si esegue; una che non diventa blocchi va dove andava")
    void aPlannedSessionWithoutACardGetsOne() {
        UUID session = UUID.randomUUID();
        UUID card = UUID.randomUUID();
        when(planned.bringToToday(ATHLETE, session, TODAY)).thenReturn(Optional.of(new PlannedSessionService.ToStart(
                session, null, SportType.RUNNING, new PlannedSessionService.Rearranged(1, null))));
        app.myono.service.PlannedSessionCards cards = mock(app.myono.service.PlannedSessionCards.class);
        when(cards.writeFor(eq(ATHLETE), eq(session), any())).thenReturn(Optional.of(card));
        controller.setSessionCards(cards);

        assertThat(controller.start(session, "home", new RedirectAttributesModelMap()))
                .isEqualTo("forward:/plans/" + card + "/execute");

        when(cards.writeFor(eq(ATHLETE), eq(session), any())).thenReturn(Optional.empty());
        when(planned.plannedFor(ATHLETE, TODAY)).thenReturn(List.of(run(session)));
        assertThat(controller.start(session, "home", new RedirectAttributesModelMap())).as("la corsa libera, come prima")
                .startsWith("redirect:/allenamento/corsa");
    }

    @Test
    @DisplayName("una corsa libera senza scheda parte dal vivo con il bersaglio della seduta")
    void aFreeRunStartsLive() {
        UUID session = UUID.randomUUID();
        when(planned.bringToToday(ATHLETE, session, TODAY)).thenReturn(Optional.of(new PlannedSessionService.ToStart(
                session, null, SportType.RUNNING, new PlannedSessionService.Rearranged(1, null))));
        when(planned.plannedFor(ATHLETE, TODAY)).thenReturn(List.of(run(session)));

        assertThat(controller.start(session, "home", new RedirectAttributesModelMap()))
                .isEqualTo("redirect:/allenamento/corsa?sport=" + SportType.RUNNING.id() + "&seduta=" + session
                        + "&da=home");
    }

    @Test
    @DisplayName("una palestra senza scheda apre «Scegli la scheda» del suo sport")
    void aGymWithoutAPlanOpensTheChoice() {
        UUID session = UUID.randomUUID();
        when(planned.bringToToday(ATHLETE, session, TODAY)).thenReturn(Optional.of(new PlannedSessionService.ToStart(
                session, null, SportType.STRENGTH, new PlannedSessionService.Rearranged(0, null))));
        when(planned.plannedFor(ATHLETE, TODAY)).thenReturn(List.of(new PlannedSessionView(session,
                SportType.STRENGTH, TODAY, null, null, (short) 60, null, null, null, PlannedStatus.PLANNED, null, null)));

        assertThat(controller.start(session, "calendario", new RedirectAttributesModelMap()))
                .isEqualTo("redirect:/allenamento?sport=" + SportType.STRENGTH.id());
    }

    @Test
    @DisplayName("una seduta che non si inizia, o uno spostamento rifiutato, torna da dove si veniva")
    void whatDoesNotStartGoesBack() {
        UUID gone = UUID.randomUUID();
        when(planned.bringToToday(ATHLETE, gone, TODAY)).thenReturn(Optional.empty());
        assertThat(controller.start(gone, "home", new RedirectAttributesModelMap())).isEqualTo("redirect:/dashboard");

        UUID refused = UUID.randomUUID();
        when(planned.bringToToday(ATHLETE, refused, TODAY)).thenReturn(Optional.of(new PlannedSessionService.ToStart(
                refused, null, SportType.RUNNING, new PlannedSessionService.Rearranged(0, "planned.move.locked"))));
        RedirectAttributesModelMap flash = new RedirectAttributesModelMap();
        assertThat(controller.start(refused, "home", flash)).isEqualTo("redirect:/dashboard");
        assertThat(flash.getFlashAttributes().get("plannedError")).isEqualTo("planned.move.locked");
        verify(events, never()).testsFollow(eq(ATHLETE), any(), any());
    }
}
