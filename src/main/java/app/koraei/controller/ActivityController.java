package app.koraei.controller;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.koraei.dto.ActivityFilter;
import app.koraei.security.CurrentUser;
import app.koraei.security.CurrentUserProvider;
import app.koraei.service.ActivityQueryService;
import app.koraei.service.TelemetryQueryService;
import app.koraei.service.ActivityService;
import app.koraei.service.DashboardService;

/**
 * Activity list, detail and deletion (RF-07, RF-08).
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

    public ActivityController(
            ActivityQueryService activityQueries,
            ActivityService activities,
            DashboardService dashboard,
            TelemetryQueryService telemetryQueries,
            CurrentUserProvider currentUserProvider) {
        this.activityQueries = activityQueries;
        this.activities = activities;
        this.dashboard = dashboard;
        this.telemetryQueries = telemetryQueries;
        this.currentUserProvider = currentUserProvider;
    }

    /**
     * The activity list, optionally filtered.
     *
     * <p>When HTMX asks for it, only the table fragment is returned instead of the whole page:
     * same controller, same template, less markup over the wire.
     *
     * @param htmxRequest set by HTMX on requests it makes; absent for a normal page load
     */
    @GetMapping("/activities")
    public String list(
            @RequestParam(required = false) String sport,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(name = "HX-Request", required = false) String htmxRequest,
            Model model) {

        CurrentUser user = currentUserProvider.get();
        ActivityFilter filter = new ActivityFilter(sport, from, to);

        model.addAttribute("activities", activityQueries.list(user.id(), filter, page));
        model.addAttribute("filter", filter);
        return htmxRequest != null ? "fragments/activity-rows :: rows" : "activity/list";
    }

    @GetMapping("/activities/{id}")
    public String detail(@PathVariable UUID id, Model model) {
        CurrentUser user = currentUserProvider.get();
        model.addAttribute("activity", activityQueries.detail(id, user.id()));
        // Charts only make sense while the samples behind them exist; past the retention window
        // they do not, and the page says so rather than showing an empty card.
        model.addAttribute("hasDetailedData", telemetryQueries.hasDetailedData(id, user.id()));
        return "activity/detail";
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
     * session still warm. Two pages have this button, so two values are all this needs to know.
     */
    private static String returnTo(String back) {
        return "/dashboard".equals(back) ? "/dashboard#last-session" : "/activities";
    }
}
