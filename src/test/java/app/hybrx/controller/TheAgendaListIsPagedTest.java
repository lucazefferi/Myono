package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import app.hybrx.dto.PlannedSessionView;
import app.hybrx.model.PlannedStatus;
import app.hybrx.model.Role;
import app.hybrx.model.SportType;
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
 * «Fuori da questa settimana» si sfoglia, dieci righe per volta (Luca, 28/09: <i>«aggiungi una logica di
 * paginazione di 10 elementi per volta»</i>). L'elenco arriva fino a un mese avanti piu' tutto cio' che e'
 * rimasto indietro, e ogni riga porta il suo pannello: trenta righe erano trenta pannelli in pagina.
 *
 * <p>Quello che va tenuto fermo, oltre al taglio: la pagina si limita (una fuori dalla fine e' l'ultima, non
 * una pagina vuota), la seduta chiesta apre la pagina che la contiene, e dopo eliminare, saltare o spostare si
 * torna alla pagina che si leggeva.
 */
class TheAgendaListIsPagedTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate MONDAY = LocalDate.of(2026, 10, 5);

    private final PlannedSessionService planned = mock(PlannedSessionService.class);
    private PlannedSessionController controller;

    @BeforeEach
    void theController() {
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(ATHLETE, "a@b.c", "A", Role.USER));
        when(planned.weeksAhead(ATHLETE)).thenReturn(4);
        when(planned.week(eq(ATHLETE), anyInt())).thenReturn(IntStream.range(0, 7)
                .mapToObj(day -> new PlannedSessionService.AgendaDay(MONDAY.plusDays(day), List.of()))
                .toList());
        when(planned.month(eq(ATHLETE), anyInt())).thenReturn(new PlannedSessionService.MonthGrid(
                YearMonth.of(2026, 10), List.of(new PlannedSessionService.MonthCell(
                        LocalDate.of(2026, 10, 1), true, false, false, List.of()))));
        UserService users = mock(UserService.class);
        when(users.getWeekPreferences(ATHLETE)).thenReturn(new UserService.WeekPreferences(null, null));
        WeekRearrangementService rearrangements = mock(WeekRearrangementService.class);
        when(rearrangements.learned(ATHLETE)).thenReturn(WeekHabits.Learned.nothing());
        controller = new PlannedSessionController(planned,
                mock(TrainingPlanService.class), users, mock(AthleteEventService.class),
                mock(ProgrammeService.class), rearrangements, current, mock(app.hybrx.service.AdaptedWeekService.class), PlannedSessionTestAthlete.today());
    }

    @AfterEach
    void forget() {
        RequestContextHolder.resetRequestAttributes();
    }

    /** {@code n} sedute fuori settimana, dopo la domenica in pagina, una al giorno. */
    private List<PlannedSessionView> outside(int n) {
        List<PlannedSessionView> rows = IntStream.range(0, n)
                .mapToObj(i -> new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING,
                        MONDAY.plusDays(7 + i), null, null, null, null, null, null,
                        PlannedStatus.PLANNED, null, null))
                .toList();
        when(planned.outsideTheWeek(eq(ATHLETE), any())).thenReturn(rows);
        return rows;
    }

    private ExtendedModelMap arrive(Integer week, UUID session, Integer page) {
        ExtendedModelMap model = new ExtendedModelMap();
        model.addAttribute("today", MONDAY.plusDays(2));
        controller.agenda(null, week, session, null, null, page, null, null, null, java.util.Locale.ITALIAN, model);
        return model;
    }

    @SuppressWarnings("unchecked")
    private static List<PlannedSessionView> shown(ExtendedModelMap model) {
        return (List<PlannedSessionView>) model.getAttribute("planned");
    }

    @Test
    @DisplayName("venticinque righe fuori settimana: dieci, dieci e cinque, e il pager sa quante sono")
    void tenAtATime() {
        List<PlannedSessionView> rows = outside(25);

        ExtendedModelMap first = arrive(null, null, null);
        assertThat(shown(first)).containsExactlyElementsOf(rows.subList(0, 10));
        assertThat(first.getAttribute("plannedTotal")).isEqualTo(25);
        assertThat(first.getAttribute("plannedPage")).isEqualTo(0);

        assertThat(shown(arrive(null, null, 1))).containsExactlyElementsOf(rows.subList(10, 20));
        ExtendedModelMap last = arrive(null, null, 2);
        assertThat(shown(last)).containsExactlyElementsOf(rows.subList(20, 25));
        assertThat(last.getAttribute("plannedForward")).as("la terza e' l'ultima").isNull();
    }

    @Test
    @DisplayName("una pagina oltre la fine e' l'ultima, sotto zero e' la prima: mai una pagina vuota")
    void thePageIsHeldToTheList() {
        List<PlannedSessionView> rows = outside(25);

        ExtendedModelMap far = arrive(null, null, 99);
        assertThat(far.getAttribute("plannedPage")).isEqualTo(2);
        assertThat(shown(far)).containsExactlyElementsOf(rows.subList(20, 25));
        assertThat(arrive(null, null, -3).getAttribute("plannedPage")).isEqualTo(0);
        assertThat(arrive(null, null, Integer.MAX_VALUE).getAttribute("plannedPage")).isEqualTo(2);
    }

    @Test
    @DisplayName("le frecce portano la settimana e il mese che si guardano, l'ancora, e la pagina a zero non si scrive")
    void theArrowsKeepTheWeekAndTheMonth() {
        outside(25);

        ExtendedModelMap first = arrive(null, null, null);
        assertThat(first.getAttribute("plannedBack")).isNull();
        assertThat(first.getAttribute("plannedForward")).isEqualTo("/planned?pagina=1#fuori");

        ExtendedModelMap middle = arrive(null, null, 1);
        assertThat(middle.getAttribute("plannedBack")).as("la prima pagina e' l'indirizzo semplice")
                .isEqualTo("/planned#fuori");
        assertThat(middle.getAttribute("plannedForward")).isEqualTo("/planned?pagina=2#fuori");

        assertThat(arrive(null, null, 2).getAttribute("plannedForward")).isNull();

        ExtendedModelMap browsing = new ExtendedModelMap();
        browsing.addAttribute("today", MONDAY.plusDays(2));
        controller.agenda(1, 3, null, null, null, 1, null, null, null, java.util.Locale.ITALIAN, browsing);
        assertThat(browsing.getAttribute("plannedBack")).isEqualTo("/planned?settimana=3&mese=1#fuori");
        assertThat(browsing.getAttribute("plannedForward")).isEqualTo("/planned?settimana=3&mese=1&pagina=2#fuori");
    }

    @Test
    @DisplayName("dieci righe o meno: una pagina sola, e niente in piu'")
    void aShortListIsOnePage() {
        List<PlannedSessionView> rows = outside(10);

        ExtendedModelMap model = arrive(null, null, null);
        assertThat(shown(model)).containsExactlyElementsOf(rows);
        assertThat(model.getAttribute("plannedForward")).as("una pagina sola").isNull();

        outside(0);
        ExtendedModelMap none = arrive(null, null, null);
        assertThat(shown(none)).isEmpty();
        assertThat(none.getAttribute("plannedPage")).isEqualTo(0);
    }

    @Test
    @DisplayName("una seduta chiesta apre la pagina che la contiene, salvo che la pagina sia scritta")
    void theRequestedSessionOpensItsPage() {
        List<PlannedSessionView> rows = outside(25);
        UUID onThirdPage = rows.get(23).id();

        ExtendedModelMap model = arrive(null, onThirdPage, null);
        assertThat(model.getAttribute("plannedPage")).isEqualTo(2);
        assertThat(shown(model)).extracting(PlannedSessionView::id).contains(onThirdPage);

        assertThat(arrive(null, onThirdPage, 0).getAttribute("plannedPage"))
                .as("con ?pagina= si sfoglia, e la seduta aperta non deve riportare indietro a ogni freccia")
                .isEqualTo(0);
        assertThat(arrive(null, UUID.randomUUID(), null).getAttribute("plannedPage"))
                .as("una seduta che non e' nell'elenco non sposta niente").isEqualTo(0);
    }

    @Test
    @DisplayName("dopo un gesto sulla riga si torna alla pagina che si leggeva, insieme a settimana e mese")
    void aGestureComesBackToThePage() {
        outside(25);
        arrive(null, null, 1);
        assertThat(PlannedSessionController.agendaWhereItWas()).isEqualTo("/planned?pagina=1");

        arrive(null, null, 0);
        assertThat(PlannedSessionController.agendaWhereItWas())
                .as("la prima pagina e' l'indirizzo semplice").isEqualTo("/planned");

        arrive(null, null, 2);
        RequestContextHolder.currentRequestAttributes().setAttribute("hybrx.agenda.week", 3,
                org.springframework.web.context.request.RequestAttributes.SCOPE_SESSION);
        RequestContextHolder.currentRequestAttributes().setAttribute("hybrx.agenda.month", 1,
                org.springframework.web.context.request.RequestAttributes.SCOPE_SESSION);
        assertThat(PlannedSessionController.agendaWhereItWas()).isEqualTo("/planned?settimana=3&mese=1&pagina=2");
    }

    @Test
    @DisplayName("eliminata l'ultima riga dell'ultima pagina si torna alla pagina di prima, non a una vuota")
    void deletingTheLastRowOfTheLastPage() {
        outside(21);
        arrive(null, null, 2);
        assertThat(PlannedSessionController.agendaWhereItWas()).isEqualTo("/planned?pagina=2");

        List<PlannedSessionView> rows = outside(20);
        ExtendedModelMap after = arrive(null, null, 2);
        assertThat(after.getAttribute("plannedPage")).isEqualTo(1);
        assertThat(shown(after)).containsExactlyElementsOf(rows.subList(10, 20));
        assertThat(PlannedSessionController.agendaWhereItWas()).isEqualTo("/planned?pagina=1");
    }
}
