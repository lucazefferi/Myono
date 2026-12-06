package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.ActivitySummary;
import app.myono.dto.DayPlan;
import app.myono.dto.PlannedSessionView;
import app.myono.model.PlannedStatus;
import app.myono.model.SportType;

/**
 * Luca, 10/10: <i>«se inserisco o arriva da fuori un allenamento della stessa disciplina in programma per il giorno, alla
 * prossima riapertura deve apparire in animazione festosa "allenamento completato!" e sparire la scheda dell'attività
 * prevista quel giorno»</i>.
 */
class ADoneSessionIsCelebratedTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 12);

    private static PlannedSessionView session(SportType sport, PlannedStatus status) {
        return new PlannedSessionView(UUID.randomUUID(), sport, TODAY, null, null, null, null, null, null, status, null,
                null);
    }

    private static ActivitySummary activity(String source, SportType sport) {
        return new ActivitySummary(UUID.randomUUID(), TODAY.atTime(18, 0).atZone(ROME).toInstant(), sport.id(), null,
                1800, 5000.0, 360.0, null, null, null, null, null, null, source, null, null, null, null);
    }

    @Test
    @DisplayName("la corsa fatta di oggi: nessuna carta in «In programma», la festa «Allenamento completato!»")
    void theDoneCardLeavesAndTheFestComes() {
        PlannedSessionView run = session(SportType.RUNNING, PlannedStatus.DONE);
        PlannedSessionView gym = session(SportType.STRENGTH, PlannedStatus.PLANNED);
        Map<String, Object> model = new HashMap<>();
        model.put("weekPlans", List.of(new DayPlan(TODAY, List.of(run, gym))));
        model.put("openDay", TODAY);
        model.put("today", TODAY);
        model.put("completedToday", app.myono.controller.DashboardController.completedToday(List.of(run, gym),
                List.of(activity("WATCH", SportType.RUNNING)), ROME, TODAY));

        String page = TemplatePages.view("fragments/week-strip :: today", model);

        String cards = page.substring(page.indexOf("class=\"week-today\""));
        assertThat(cards).as("la palestra da fare resta").contains("Palestra")
                .as("la corsa fatta non c'è più").doesNotContain(">Corsa<").doesNotContain("next-planned-done");
        // La festa ha un frammento suo dal 03/11, fuori dalla scheda unica di «In programma».
        String fest = TemplatePages.view("fragments/week-strip :: todayFest", model);
        assertThat(fest).contains("data-fest=\"completato\"")
                .contains("data-fest-key=\"completato-" + run.id() + "\"")
                .contains("data-fest-label=\"Allenamento completato!\"");
    }

    @Test
    @DisplayName("l'ultima seduta del giorno fatta e nessuna carta sotto la settimana: la festa c'e' lo stesso")
    void theFestDoesNotNeedTheBox() throws Exception {
        // La festa serve proprio quando la seduta fatta era l'ultima e non resta nessuna carta: sta fuori dalle carte (dal 03/11
        // fuori dalla scheda «In programma», dal 06/12 fuori da quelle sotto la settimana).
        PlannedSessionView run = session(SportType.RUNNING, PlannedStatus.DONE);
        HomePages home = new HomePages();
        org.springframework.ui.ExtendedModelMap model = home.model(Map.of());
        model.addAttribute("today", TODAY);
        model.addAttribute("when", new AvailableInTheAppTest.Clock(ROME));
        model.addAttribute("nativeApp", false);
        model.addAttribute("dailyCheckIn", new app.myono.dto.DailyCheckInView(TODAY, 4, 2, 2, 2, 4, java.util.Set.of(), null,
                java.time.Instant.parse("2026-09-26T06:30:00Z")));
        model.addAttribute("completedToday", app.myono.controller.DashboardController.completedToday(List.of(run),
                List.of(activity("WATCH", SportType.RUNNING)), ROME, TODAY));

        String main = TheHomeRendersWholeTest.renderMain("dashboard/index", model);

        assertThat(TemplatePages.element(main, "class=\"plan-next\"")).doesNotContain("checkup-card")
                .doesNotContain("week-plan-day");
        assertThat(main).contains("data-fest-key=\"completato-" + run.id() + "\"");
    }

    @Test
    @DisplayName("sotto la settimana la corsa fatta resta, con «Fatta»")
    void underTheWeekItStays() {
        PlannedSessionView run = session(SportType.RUNNING, PlannedStatus.DONE);
        Map<String, Object> model = new HashMap<>();
        model.put("weekPlans", List.of(new DayPlan(TODAY, List.of(run))));
        model.put("today", TODAY);

        assertThat(TemplatePages.view("fragments/week-strip :: plans", model)).contains("next-planned-done");
    }

    @Test
    @DisplayName("chiusa con «Esegui»: il riepilogo ha già fatto la sua festa, e la home non ne fa una seconda")
    void notTwiceForTheTracker() {
        PlannedSessionView gym = session(SportType.STRENGTH, PlannedStatus.DONE);
        PlannedSessionView run = session(SportType.RUNNING, PlannedStatus.DONE);
        PlannedSessionView walk = session(SportType.WALKING, PlannedStatus.PLANNED);

        assertThat(app.myono.controller.DashboardController.completedToday(List.of(gym, run, walk),
                List.of(activity("IN_APP", SportType.STRENGTH), activity("MANUAL", SportType.RUNNING)), ROME, TODAY))
                .containsExactly(run);
    }

    /** Un allenamento di ieri fatto qui non toglie la festa di oggi. */
    @Test
    @DisplayName("un «Esegui» di ieri non conta oggi")
    void yesterdayDoesNotCount() {
        PlannedSessionView gym = session(SportType.STRENGTH, PlannedStatus.DONE);
        ActivitySummary yesterday = new ActivitySummary(UUID.randomUUID(),
                Instant.parse("2026-10-11T17:00:00Z"), "STRENGTH", null, 3600, null, null, null, null, null, null, null,
                null, "IN_APP", null, null, null, null);
        assertThat(app.myono.controller.DashboardController.completedToday(List.of(gym), List.of(yesterday), ROME,
                TODAY)).containsExactly(gym);
    }
}
