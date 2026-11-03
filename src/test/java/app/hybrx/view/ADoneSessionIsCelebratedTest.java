package app.hybrx.view;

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

import app.hybrx.dto.ActivitySummary;
import app.hybrx.dto.DayPlan;
import app.hybrx.dto.PlannedSessionView;
import app.hybrx.model.PlannedStatus;
import app.hybrx.model.SportType;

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
        model.put("completedToday", app.hybrx.controller.DashboardController.completedToday(List.of(run, gym),
                List.of(activity("STRAVA", SportType.RUNNING)), ROME, TODAY));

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
    @DisplayName("l'ultima seduta del giorno fatta e niente sotto: la scheda «In programma» non c'e', la festa si'")
    void theFestDoesNotNeedTheBox() throws Exception {
        // Dal 03/11 le carte stanno in una scheda unica che c'e' solo con una carta dentro (comingUp non nullo): la festa
        // serve proprio quando la seduta fatta era l'ultima, e non puo' stare dentro alla scheda.
        PlannedSessionView run = session(SportType.RUNNING, PlannedStatus.DONE);
        HomePages home = new HomePages();
        org.springframework.ui.ExtendedModelMap model = home.model(Map.of());
        model.addAttribute("today", TODAY);
        model.addAttribute("when", new AvailableInTheAppTest.Clock(ROME));
        model.addAttribute("nativeApp", false);
        model.addAttribute("comingUp", null);
        model.addAttribute("completedToday", app.hybrx.controller.DashboardController.completedToday(List.of(run),
                List.of(activity("STRAVA", SportType.RUNNING)), ROME, TODAY));

        String main = TheHomeRendersWholeTest.renderMain("dashboard/index", model);

        assertThat(main).doesNotContain("coming-up-box").doesNotContain("checkup-card")
                .contains("data-fest-key=\"completato-" + run.id() + "\"");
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

        assertThat(app.hybrx.controller.DashboardController.completedToday(List.of(gym, run, walk),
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
        assertThat(app.hybrx.controller.DashboardController.completedToday(List.of(gym), List.of(yesterday), ROME,
                TODAY)).containsExactly(gym);
    }
}
