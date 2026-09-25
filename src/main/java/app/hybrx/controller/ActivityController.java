package app.hybrx.controller;

import java.util.UUID;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.hybrx.dto.ActivityDetail;
import app.hybrx.dto.ActivityLaps;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.ActivityQueryService;
import app.hybrx.service.TelemetryQueryService;
import app.hybrx.service.ActivityService;
import app.hybrx.service.DashboardService;
import app.hybrx.service.strava.StravaCharts;

/**
 * Activity detail and deletion (RF-08).
 *
 * <p>The list is gone, and it is worth saying where it went. "Storico allenamenti" reads both
 * tables in one UNION - sedute di palestra e attivita' importate, ordinate per data, deduplicate -
 * so this page was a second list of the same workouts under a second name, with its own filters and
 * its own pager. Two lists of one thing is one list too many: whichever an athlete opened, they had
 * to wonder what the other one held.
 *
 * <p>What is left here is what only this page does: one workout in full, with its chart and its
 * heart-rate zones, which the history links to.
 *
 * <p>A thin adapter, as every controller here is: read the request, call a service, choose a view.
 * Note that no endpoint accepts a user id — the athlete always comes from the security context, so
 * changing a URL cannot reach another person's data (spec §7.6).
 */
@Controller
public class ActivityController {

    private final ActivityQueryService activityQueries;
    private final ActivityService activities;
    private final DashboardService dashboard;
    private final TelemetryQueryService telemetryQueries;
    private final CurrentUserProvider currentUserProvider;
    private final StravaCharts stravaCharts;

    public ActivityController(
            ActivityQueryService activityQueries,
            ActivityService activities,
            DashboardService dashboard,
            TelemetryQueryService telemetryQueries,
            CurrentUserProvider currentUserProvider,
            StravaCharts stravaCharts) {
        this.activityQueries = activityQueries;
        this.activities = activities;
        this.dashboard = dashboard;
        this.telemetryQueries = telemetryQueries;
        this.currentUserProvider = currentUserProvider;
        this.stravaCharts = stravaCharts;
    }

    @GetMapping("/activities/{id}")
    public String detail(@PathVariable UUID id, Model model) {
        CurrentUser user = currentUserProvider.get();
        ActivityDetail activity = activityQueries.detail(id, user.id());
        model.addAttribute("activity", activity);
        // Charts only make sense while the samples behind them exist, and they often do not: the
        // phone brings the summary only, and past the retention window a .FIT's samples are gone.
        // The page says so rather than showing an empty card.
        boolean detailed = telemetryQueries.hasDetailedData(id, user.id());
        model.addAttribute("hasDetailedData", detailed);
        if (!detailed) {
            // A Strava workout asks Strava for them - once, through the queue (StravaCharts) - and
            // the page says they are on their way, or that Strava had none.
            model.addAttribute("chartsFromStrava", stravaCharts.askFor(user.id(), activity));
        }
        // The watch's lap table (25/09). Read after the ownership check above, and with the athlete
        // in the query too. A Strava workout imported before the laps were read asks for them once.
        ActivityLaps lapTable = activityQueries.laps(id, user.id());
        model.addAttribute("laps", lapTable);
        if (lapTable.isEmpty()) {
            stravaCharts.askForLaps(user.id(), activity);
        }
        return "activity/detail";
    }

    /**
     * The effective time, from the activity page (Davide, 25/09).
     *
     * <p>Three boxes - hours, minutes, seconds - and all three empty is going back to the device's
     * time. Checked here as well as in the page: the boxes' own ranges (the browser's are a
     * suggestion), and then {@link ActivityService#setEffectiveTime} for more than zero and no more than
     * the elapsed time, on this athlete's activity only.
     */
    @PostMapping("/activities/{id}/time")
    public String setEffectiveTime(@PathVariable UUID id,
            @RequestParam(name = "hours", required = false) Integer hours,
            @RequestParam(name = "minutes", required = false) Integer minutes,
            @RequestParam(name = "seconds", required = false) Integer seconds,
            RedirectAttributes redirectAttributes) {
        CurrentUser user = currentUserProvider.get();
        Integer total = totalOf(hours, minutes, seconds);
        boolean boxesInRange = inRange(hours, 0, 24) && inRange(minutes, 0, 59) && inRange(seconds, 0, 59);
        ActivityService.TimeCorrection result = !boxesInRange
                ? ActivityService.TimeCorrection.OUT_OF_RANGE
                : activities.setEffectiveTime(user.id(), id, total);
        if (result == ActivityService.TimeCorrection.OUT_OF_RANGE) {
            redirectAttributes.addFlashAttribute("errorKey", "activity.time.refused");
        } else {
            // The pace and the load moved: every figure built on them is stale.
            dashboard.invalidate(user.id());
            redirectAttributes.addFlashAttribute("successKey",
                    result == ActivityService.TimeCorrection.SAVED ? "activity.time.saved" : "activity.time.cleared");
        }
        return "redirect:/activities/" + id;
    }

    /** Null when all three boxes are empty: the athlete handing the time back to the device. */
    static Integer totalOf(Integer hours, Integer minutes, Integer seconds) {
        if (hours == null && minutes == null && seconds == null) {
            return null;
        }
        return (hours == null ? 0 : hours) * 3600 + (minutes == null ? 0 : minutes) * 60
                + (seconds == null ? 0 : seconds);
    }

    private static boolean inRange(Integer value, int min, int max) {
        return value == null || (value >= min && value <= max);
    }

    /**
     * Deletes a workout, its telemetry (through the schema's cascade) and the cached figures
     * built from it.
     *
     * <p>POST rather than DELETE because it comes from an HTML form, and it is CSRF-protected like
     * every other state-changing request.
     */
    @PostMapping("/activities/{id}/delete")
    public String delete(@PathVariable UUID id,
            @RequestParam(name = "back", required = false) String back,
            RedirectAttributes redirectAttributes) {
        CurrentUser user = currentUserProvider.get();
        activities.delete(id, user.id());
        dashboard.invalidate(user.id());
        redirectAttributes.addFlashAttribute("successKey", "activity.deleted");
        return "redirect:" + returnTo(back);
    }

    /**
     * Where to land after a deletion.
     *
     * <p>Davide asked for a delete under each session on the dashboard - his own tests of the gym
     * schedules had left workouts he could not remove without going to the history page - and a
     * delete pressed on the dashboard has to come back to the dashboard.
     *
     * <p>An allow-list and not the parameter itself. "Send me back where I came from" written as a
     * redirect to whatever the request asked for is an open redirect: a link to
     * /activities/x/delete?back=https://elsewhere would bounce the athlete off this site with their
     * session still warm. Three pages have this button now, so three values are all this needs to
     * know — and an unknown value lands on the history, which is where a deleted workout used to be
     * listed.
     *
     * <p>L'agenda e' la terza, ed e' entrata con il difetto che ha corretto: <i>"se in homepage
     * inserisco un'attivita' manualmente, nella schermata del calendario non risulta e non posso
     * eliminarla"</i>. Torna sull'ancora della settimana e non in cima alla pagina, per la stessa
     * ragione per cui ci torna ogni altro comando di quella carta: <i>"quando elimino qualcosa non
     * deve riportarmi in cima alla schermata"</i>.
     */
    private static String returnTo(String back) {
        return switch (back == null ? "" : back) {
            case "/dashboard" -> "/dashboard#last-session";
            case "/planned" -> "/planned#settimana";
            default -> "/sessions";
        };
    }
}
