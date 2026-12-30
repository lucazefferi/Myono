package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.ConditionToday;
import app.myono.dto.DailyCheckInForm;
import app.myono.dto.DashboardSummary;
import app.myono.dto.RecoveryPace;
import app.myono.dto.WorkoutCost;

/**
 * The condition sheet renders with a workout in it (21/12). It named today's condition {@code today}, the name the page
 * already gives to today's date, and the day of each workout ({@code last-session :: dayWord}) asked whether the workout
 * was «on» the condition: the home of anyone with a workout in the last four days stopped rendering.
 */
class TheConditionSheetRendersTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    @Test
    @DisplayName("con un allenamento di ieri il foglio si rende e dice «Ieri»")
    void aWorkoutOfYesterdayRenders() {
        WorkoutCost yesterday = new WorkoutCost(UUID.randomUUID(),
                LocalDate.now(ROME).minusDays(1).atTime(23, 59).atZone(ROME).toInstant(), 60, WorkoutCost.Basis.EFFORT)
                .named("Ripetute", "running");
        Map<String, Object> model = new HashMap<>();
        model.put("summary", new DashboardSummary(100, 1.0, List.of(), List.of(), List.of(),
                DashboardSummary.PlannedWeek.none(), ConditionToday.none(), List.of(yesterday), RecoveryPace.usual()));
        model.put("energy", new app.myono.dto.DailyEnergy(232, false, 353));
        model.put("checkInForm", new DailyCheckInForm());
        model.put("when", new AvailableInTheAppTest.Clock(ROME));
        model.put("today", LocalDate.now(ROME));

        String page = TemplatePages.view("fragments/readiness-hero :: hero", model);
        String sheet = page.substring(page.indexOf("id=\"condizione\""), page.indexOf("</dialog>", page.indexOf("id=\"condizione\"")));

        assertThat(sheet).contains("Ripetute").contains("Ieri");
    }
}
