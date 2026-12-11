package app.myono.controller;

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

import app.myono.dto.OutsideWeek;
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
 * «Le prossime settimane» si sfoglia a settimane (11/12; dal 28/09 erano dieci righe, Luca: <i>«aggiungi una logica di
 * paginazione di 10 elementi per volta»</i>): cinque settimane per pagina, un mese, quanto arriva l'elenco - quasi sempre
 * una pagina sola, e il pager resta per il mese che ne ha di più.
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
        controller = new PlannedSessionController(planned,
                mock(TrainingPlanService.class), mock(AthleteEventService.class),
                mock(ProgrammeService.class), current, mock(app.myono.service.AdaptedWeekService.class), PlannedSessionTestAthlete.today(),
                mock(app.myono.service.WeekAvailabilityService.class));
    }

    @AfterEach
    void forget() {
        RequestContextHolder.resetRequestAttributes();
    }

    /** {@code n} settimane fuori da quella in pagina, una seduta ciascuna. */
    private List<PlannedSessionView> outside(int n) {
        List<PlannedSessionView> rows = IntStream.range(0, n)
                .mapToObj(i -> new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING,
                        MONDAY.plusWeeks(1 + i), null, null, null, null, null, null,
                        PlannedStatus.PLANNED, null, null))
                .toList();
        when(planned.outsideTheWeek(eq(ATHLETE), any())).thenReturn(rows);
        return rows;
    }

    private ExtendedModelMap arrive(Integer week, UUID session, Integer page) {
        ExtendedModelMap model = new ExtendedModelMap();
        model.addAttribute("today", MONDAY.plusDays(2));
        controller.agenda(null, week, session, null, page, null, null, null, null, null, java.util.Locale.ITALIAN, model);
        return model;
    }

    /** The sessions of the weeks on the page. */
    @SuppressWarnings("unchecked")
    private static List<PlannedSessionView> shown(ExtendedModelMap model) {
        return ((List<OutsideWeek>) model.getAttribute("plannedWeeks")).stream()
                .flatMap(w -> w.sessions().stream()).toList();
    }

    @Test
    @DisplayName("dodici settimane fuori: cinque, cinque e due, e il pager sa quante sedute sono")
    void fiveWeeksAtATime() {
        List<PlannedSessionView> rows = outside(12);

        ExtendedModelMap first = arrive(null, null, null);
        assertThat(shown(first)).containsExactlyElementsOf(rows.subList(0, 5));
        assertThat(first.getAttribute("plannedTotal")).isEqualTo(12);
        assertThat(first.getAttribute("plannedPage")).isEqualTo(0);

        assertThat(shown(arrive(null, null, 1))).containsExactlyElementsOf(rows.subList(5, 10));
        ExtendedModelMap last = arrive(null, null, 2);
        assertThat(shown(last)).containsExactlyElementsOf(rows.subList(10, 12));
        assertThat(last.getAttribute("plannedForward")).as("la terza e' l'ultima").isNull();
    }

    @Test
    @DisplayName("una pagina oltre la fine e' l'ultima, sotto zero e' la prima: mai una pagina vuota")
    void thePageIsHeldToTheList() {
        List<PlannedSessionView> rows = outside(12);

        ExtendedModelMap far = arrive(null, null, 99);
        assertThat(far.getAttribute("plannedPage")).isEqualTo(2);
        assertThat(shown(far)).containsExactlyElementsOf(rows.subList(10, 12));
        assertThat(arrive(null, null, -3).getAttribute("plannedPage")).isEqualTo(0);
        assertThat(arrive(null, null, Integer.MAX_VALUE).getAttribute("plannedPage")).isEqualTo(2);
    }

    @Test
    @DisplayName("le frecce portano la settimana e il mese che si guardano, l'ancora, e la pagina a zero non si scrive")
    void theArrowsKeepTheWeekAndTheMonth() {
        outside(12);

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
        controller.agenda(1, 3, null, null, 1, null, null, null, null, null, java.util.Locale.ITALIAN, browsing);
        assertThat(browsing.getAttribute("plannedBack")).isEqualTo("/planned?settimana=3&mese=1#fuori");
        assertThat(browsing.getAttribute("plannedForward")).isEqualTo("/planned?settimana=3&mese=1&pagina=2#fuori");
    }

    @Test
    @DisplayName("cinque settimane o meno: una pagina sola, e niente in piu'")
    void aShortListIsOnePage() {
        List<PlannedSessionView> rows = outside(5);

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
        List<PlannedSessionView> rows = outside(12);
        UUID onThirdPage = rows.get(11).id();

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
        outside(12);
        arrive(null, null, 1);
        assertThat(PlannedSessionController.agendaWhereItWas()).isEqualTo("/planned?pagina=1");

        arrive(null, null, 0);
        assertThat(PlannedSessionController.agendaWhereItWas())
                .as("la prima pagina e' l'indirizzo semplice").isEqualTo("/planned");

        arrive(null, null, 2);
        RequestContextHolder.currentRequestAttributes().setAttribute("myono.agenda.week", 3,
                org.springframework.web.context.request.RequestAttributes.SCOPE_SESSION);
        RequestContextHolder.currentRequestAttributes().setAttribute("myono.agenda.month", 1,
                org.springframework.web.context.request.RequestAttributes.SCOPE_SESSION);
        assertThat(PlannedSessionController.agendaWhereItWas()).isEqualTo("/planned?settimana=3&mese=1&pagina=2");
    }

    @Test
    @DisplayName("eliminata l'ultima seduta dell'ultima pagina si torna alla pagina di prima, non a una vuota")
    void deletingTheLastRowOfTheLastPage() {
        outside(11);
        arrive(null, null, 2);
        assertThat(PlannedSessionController.agendaWhereItWas()).isEqualTo("/planned?pagina=2");

        List<PlannedSessionView> rows = outside(10);
        ExtendedModelMap after = arrive(null, null, 2);
        assertThat(after.getAttribute("plannedPage")).isEqualTo(1);
        assertThat(shown(after)).containsExactlyElementsOf(rows.subList(5, 10));
        assertThat(PlannedSessionController.agendaWhereItWas()).isEqualTo("/planned?pagina=1");
    }
}
