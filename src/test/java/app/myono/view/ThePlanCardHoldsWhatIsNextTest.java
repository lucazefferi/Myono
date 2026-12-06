package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.DailyCheckInView;
import app.myono.dto.PlannedSessionView;
import app.myono.model.PlannedStatus;
import app.myono.model.SportType;

/**
 * «In programma» dentro «Piano di allenamento» (Luca, 06/12: <i>«Inglobiamo queste due box, in programma diventa "piano di
 * allenamento", sotto c'è la settimana schematizzata [...] e il bottone "riorganizza la settimana", poi sotto ancora le card
 * delle prossime due attività in programma (con aggiunta di quella del check-up che prende il primo posto e sotto rimane solo
 * la prossima in programma finché non è fatto, appena fatto sparisce e tornano la prossima e quella dopo). Sotto le card le
 * pastiglie attuali di prossima gara o prossimo evento»</i>). La Home vera, resa dal controller vero.
 */
class ThePlanCardHoldsWhatIsNextTest {

    private static final String NEXT = "class=\"plan-next\"";

    private static HomePages withGymTodayAndRunTomorrow() {
        HomePages pages = new HomePages();
        LocalDate today = BodyPages.NOW.today();
        PlannedSessionView gym = new PlannedSessionView(UUID.randomUUID(), SportType.STRENGTH, today, null, null,
                (short) 60, UUID.randomUUID(), "Gambe", null, PlannedStatus.PLANNED, null, null, null);
        PlannedSessionView run = new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING, today.plusDays(1), null,
                new BigDecimal("16"), (short) 95, null, null, null, PlannedStatus.PLANNED, null, null, null);
        when(pages.planned.shownBetween(any(), any(), any())).thenReturn(List.of(gym, run));
        when(pages.planned.next(any())).thenReturn(List.of(gym, run));
        return pages;
    }

    @Test
    @DisplayName("una carta sola: le carte sotto «Riorganizza la settimana» e sopra le date segnate, e la testata «In programma» non c'è")
    void oneCard() throws Exception {
        String main = withGymTodayAndRunTomorrow().render(Map.of());

        assertThat(main).doesNotContain("coming-up-box").doesNotContain("id=\"in-programma-titolo\"")
                .doesNotContain("class=\"coming-up-line\"");
        String plan = TemplatePages.element(main, "id=\"sezione-programma\"");
        assertThat(plan).contains(NEXT);
        assertThat(plan.indexOf(NEXT)).as("sotto «Riorganizza la settimana»").isGreaterThan(plan.indexOf("week-replan"))
                .as("sopra le date segnate").isLessThan(plan.indexOf("id=\"date-segnate\""))
                .as("sopra «Crea un piano»").isLessThan(plan.indexOf("class=\"next-commands\""));
        assertThat(TemplatePages.element(plan, NEXT)).as("«Vai al tuo programma» del coach porta qui")
                .contains("id=\"in-programma\"").contains("data-anchor-wins");
    }

    @Test
    @DisplayName("con il check-up da fare: il check-up in cima e sotto solo la prossima attività")
    void theCheckUpTakesTheFirstPlace() throws Exception {
        String next = TemplatePages.element(withGymTodayAndRunTomorrow().render(Map.of()), NEXT);

        assertThat(next).contains("checkup-card").contains("Palestra").doesNotContain(">Corsa<");
        assertThat(next.indexOf("checkup-card")).isLessThan(next.indexOf("Palestra"));
    }

    @Test
    @DisplayName("fatto il check-up: sparisce, e tornano la prossima attività e quella dopo")
    void thenTheNextTwo() throws Exception {
        HomePages pages = withGymTodayAndRunTomorrow();
        when(pages.checkIns.today(any())).thenReturn(Optional.of(new DailyCheckInView(BodyPages.NOW.today(), 4, 2, 2, 2, 4,
                Set.of(), null, Instant.parse("2026-09-26T06:30:00Z"))));
        String next = TemplatePages.element(pages.render(Map.of()), NEXT);

        assertThat(next).doesNotContain("checkup-card").contains("Palestra").contains(">Corsa<");
        assertThat(next.indexOf("Palestra")).isLessThan(next.indexOf(">Corsa<"));
    }

    @Test
    @DisplayName("senza carte il contenitore non c'è: fra la settimana e le date il passo resta uno")
    void noCardsNoBox() throws Exception {
        HomePages pages = new HomePages();
        when(pages.checkIns.today(any())).thenReturn(Optional.of(new DailyCheckInView(BodyPages.NOW.today(), 4, 2, 2, 2, 4,
                Set.of(), null, Instant.parse("2026-09-26T06:30:00Z"))));
        assertThat(pages.render(Map.of())).doesNotContain(NEXT).doesNotContain("id=\"in-programma\"");
    }
}
