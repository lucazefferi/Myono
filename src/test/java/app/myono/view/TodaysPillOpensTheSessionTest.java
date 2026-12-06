package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.DayPlan;
import app.myono.dto.PlannedSessionView;
import app.myono.model.PlannedStatus;
import app.myono.model.SportType;

/**
 * La pastiglia di oggi in «Questa settimana» apre la seduta del giorno (06/12, Luca: <i>«Toccando la pastiglia dell'attività di
 * oggi deve rimandare alla scheda dettagliata se ci sono attività programmate»</i>): la sua scheda, o l'agenda aperta su di lei
 * se scheda non ne ha. Senza sedute oggi resta un disegno.
 */
class TodaysPillOpensTheSessionTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 6);

    private static PlannedSessionView session(SportType sport, UUID planId, PlannedStatus status) {
        return new PlannedSessionView(UUID.randomUUID(), sport, TODAY, null, null, null, planId,
                planId == null ? null : "Gambe", null, status, null, null);
    }

    @Test
    @DisplayName("una da fare prima di una fatta, una con la scheda prima di una senza; una saltata non conta")
    void whichSessionOpens() {
        PlannedSessionView run = session(SportType.RUNNING, null, PlannedStatus.PLANNED);
        PlannedSessionView gym = session(SportType.STRENGTH, UUID.randomUUID(), PlannedStatus.PLANNED);
        PlannedSessionView done = session(SportType.STRENGTH, UUID.randomUUID(), PlannedStatus.DONE);
        PlannedSessionView skipped = session(SportType.STRENGTH, UUID.randomUUID(), PlannedStatus.SKIPPED);

        assertThat(DayPlan.toOpenOn(List.of(new DayPlan(TODAY, List.of(done, run, gym))), TODAY)).contains(gym);
        assertThat(DayPlan.toOpenOn(List.of(new DayPlan(TODAY, List.of(done, run))), TODAY)).contains(run);
        assertThat(DayPlan.toOpenOn(List.of(new DayPlan(TODAY, List.of(done))), TODAY)).as("fatta, si apre lo stesso")
                .contains(done);
        assertThat(DayPlan.toOpenOn(List.of(new DayPlan(TODAY, List.of(skipped))), TODAY)).isEmpty();
        assertThat(DayPlan.toOpenOn(List.of(new DayPlan(TODAY.plusDays(1), List.of(gym))), TODAY)).as("un altro giorno")
                .isEmpty();
        assertThat(DayPlan.toOpenOn(null, TODAY)).isEmpty();
    }

    @Test
    @DisplayName("la pastiglia di oggi è il collegamento alla scheda, o all'agenda; senza sedute è una pillola")
    void thePillIsALink() {
        PlannedSessionView gym = session(SportType.STRENGTH, UUID.randomUUID(), PlannedStatus.PLANNED);
        String withPlan = tile(gym);
        assertThat(withPlan).contains("<a class=\"week-col is-today has-sport\" href=\"/plans/" + gym.planId() + "\"")
                .contains("aria-label=\"Apri la seduta di oggi\"");
        assertThat(withPlan.split("class=\"week-col ", -1)).as("sette pillole").hasSize(8);

        PlannedSessionView run = session(SportType.RUNNING, null, PlannedStatus.PLANNED);
        assertThat(tile(run)).contains("<a class=\"week-col is-today has-sport\" href=\"/planned?seduta=" + run.id()
                + "#settimana\"");

        String none = tile(null);
        assertThat(none).doesNotContain("<a class=\"week-col").contains("<span class=\"week-col is-today\" aria-hidden=\"true\"");
    }

    private static String tile(PlannedSessionView opens) {
        Map<String, Object> model = new HashMap<>();
        model.put("today", TODAY);
        model.put("summary", new app.myono.dto.DashboardSummary(0, 1.0, List.of(),
                List.of(org.mockito.Mockito.mock(app.myono.dto.ActivitySummary.class)), List.of(),
                new app.myono.dto.DashboardSummary.PlannedWeek(List.of(new app.myono.dto.DashboardSummary.DisciplineProgress(
                        SportType.RUNNING, app.myono.dto.DashboardSummary.DisciplineProgress.Unit.SESSIONS, 2, 4))),
                app.myono.dto.ConditionToday.none()));
        String icon = opens == null ? "" : SportType.iconFor(opens.sport().name());
        model.put("weekColumns", new app.myono.dto.WeekColumns(List.of("past", "past", "past", "past", "past", "past", "today"),
                List.of(false, false, false, false, false, false, opens != null), List.of("", "", "", "", "", "", icon),
                List.of(false, false, false, false, false, false, false)));
        model.put("weekTodayOpens", opens);
        model.put("checkInForm", new app.myono.dto.DailyCheckInForm());
        model.put("energy", new app.myono.dto.DailyEnergy(0, false, 0));
        model.put("healthEnabled", false);
        return TemplatePages.element(TemplatePages.view("fragments/readiness-hero :: hero", model), "tile-week");
    }
}
