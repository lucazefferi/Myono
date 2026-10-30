package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import app.hybrx.model.Role;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.AthleteEventService;
import app.hybrx.service.PlannedSessionService;
import app.hybrx.service.ProgrammeService;
import app.hybrx.service.TrainingPlanService;
import app.hybrx.service.UserService;
import app.hybrx.service.WeekHabits;
import app.hybrx.service.WeekRearrangementService;

/**
 * Dopo un gesto sull'agenda si torna alla settimana e al mese che si stavano guardando.
 *
 * <p><b>Scan S-063.</b> Eliminare, saltare o spostare riportava sempre a «questa settimana», con lo
 * scroll di prima: su una settimana sfogliata tre in avanti sembrava che il gesto non fosse servito.
 */
class TheAgendaComesBackToTheSameWeekTest {

    @AfterEach
    void forget() {
        RequestContextHolder.resetRequestAttributes();
    }

    private static MockHttpServletRequest aRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        return request;
    }

    @Test
    @DisplayName("tre settimane avanti e un mese avanti: si torna lì")
    void itComesBackWhereItWas() {
        MockHttpServletRequest request = aRequest();
        request.getSession().setAttribute("hybrx.agenda.week", 3);
        request.getSession().setAttribute("hybrx.agenda.month", 1);

        assertThat(PlannedSessionController.agendaWhereItWas()).isEqualTo("/planned?settimana=3&mese=1");
    }

    /**
     * Il giro intero, con il controller vero: aprire la settimana 3 e il mese 1, correggere una seduta,
     * e tornare lì. La prova qui sopra scrive a mano gli attributi di sessione, quindi togliere il
     * punto in cui la pagina li ricorda la lasciava verde (S-128).
     */
    @Test
    @DisplayName("aperta la settimana 3, dopo una correzione si torna alla settimana 3")
    void theAgendaRemembersTheWeekItShowed() {
        aRequest();
        UUID athlete = UUID.randomUUID();
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(athlete, "a@b.c", "A", Role.USER));
        PlannedSessionService planned = mock(PlannedSessionService.class);
        LocalDate monday = LocalDate.of(2026, 10, 12);
        when(planned.weeksAhead(athlete)).thenReturn(12);
        when(planned.week(athlete, 3)).thenReturn(IntStream.range(0, 7)
                .mapToObj(day -> new PlannedSessionService.AgendaDay(monday.plusDays(day), List.of()))
                .toList());
        when(planned.month(athlete, 1)).thenReturn(new PlannedSessionService.MonthGrid(
                YearMonth.of(2026, 10), List.of(new PlannedSessionService.MonthCell(
                        LocalDate.of(2026, 10, 1), true, false, false, List.of()))));
        UserService users = mock(UserService.class);
        when(users.getWeekPreferences(athlete)).thenReturn(new UserService.WeekPreferences(null, null));
        WeekRearrangementService rearrangements = mock(WeekRearrangementService.class);
        when(rearrangements.learned(athlete)).thenReturn(WeekHabits.Learned.nothing());
        PlannedSessionController controller = new PlannedSessionController(planned,
                mock(TrainingPlanService.class), users,
                mock(AthleteEventService.class), mock(ProgrammeService.class), rearrangements, current, mock(app.hybrx.service.AdaptedWeekService.class), PlannedSessionTestAthlete.today());

        controller.agenda(1, 3, null, null, null, null, null, null, null, java.util.Locale.ITALIAN, new ExtendedModelMap());
        String back = controller.edit(UUID.randomUUID(), monday.plusDays(1).toString(), null, "RUNNING", null,
                null, null, null, null, null, new RedirectAttributesModelMap());

        assertThat(back).isEqualTo("redirect:/planned?settimana=3&mese=1");

        // Dalla piega di una carta della home (04/10) «Salta» torna alla settimana della home; un valore qualunque
        // no, e l'indirizzo non arriva mai dal modulo. «Sposta» dalla home porta all'agenda (05/10), quindi qui non passa.
        assertThat(controller.skip(UUID.randomUUID(), "dashboard", new RedirectAttributesModelMap()))
                .isEqualTo("redirect:/dashboard#sezione-programma");
        assertThat(controller.skip(UUID.randomUUID(), "https://altrove.example", new RedirectAttributesModelMap()))
                .isEqualTo("redirect:/planned?settimana=3&mese=1");
    }

    @Test
    @DisplayName("sulla settimana e sul mese di oggi l'indirizzo resta quello semplice")
    void todayIsThePlainAddress() {
        aRequest();

        assertThat(PlannedSessionController.agendaWhereItWas()).isEqualTo("/planned");
    }
}
