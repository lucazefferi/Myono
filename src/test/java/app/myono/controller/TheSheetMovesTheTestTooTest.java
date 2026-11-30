package app.myono.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.model.Role;
import app.myono.model.SportType;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteEventService;
import app.myono.service.PlannedSessionService;
import app.myono.service.ProgrammeService;
import app.myono.service.TrainingPlanService;

/**
 * Il foglio «Modifica» che cambia il giorno sposta la seduta a mano (30/11), e la data «Test» va con lei come nel
 * trascinamento ({@link AthleteEventService#testsFollow}): senza, una riscrittura teneva la seduta sul giorno nuovo, non la
 * riconosceva come il test, toglieva la data e ne scriveva un altro (revisione del 30/11). Con lo stesso giorno, o respinto,
 * niente si sposta.
 */
class TheSheetMovesTheTestTooTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID SESSION = UUID.randomUUID();
    private static final LocalDate THURSDAY = LocalDate.of(2026, 12, 3);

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
        when(planned.asMove(eq(ATHLETE), eq(SESSION), any())).thenAnswer(call -> Optional.of(
                new PlannedSessionService.Moved(SESSION, SportType.RUNNING, THURSDAY, call.getArgument(2))));
    }

    @AfterEach
    void forget() {
        RequestContextHolder.resetRequestAttributes();
    }

    private void save(String day) {
        controller.edit(SESSION, day, null, "RUNNING", "8", null, null, null, null, null, null,
                new RedirectAttributesModelMap());
    }

    @Test
    @DisplayName("un giorno nuovo dal foglio: la data «Test» segue la seduta")
    void aNewDayTakesTheTestAlong() {
        save("2026-12-04");
        verify(events).testsFollow(ATHLETE, List.of(new PlannedSessionService.Moved(SESSION, SportType.RUNNING, THURSDAY,
                LocalDate.of(2026, 12, 4))), List.of(SESSION));
    }

    @Test
    @DisplayName("lo stesso giorno, o il foglio respinto: niente segue")
    void theSameDayOrARefusalMovesNothing() {
        save("2026-12-03");
        when(planned.update(eq(ATHLETE), eq(SESSION), any())).thenReturn("planned.error.distance");
        save("2026-12-05");
        verify(events, never()).testsFollow(any(), any(), any());
    }
}
