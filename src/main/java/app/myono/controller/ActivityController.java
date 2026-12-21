package app.myono.controller;

import java.util.UUID;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.myono.dto.ActivityDetail;
import app.myono.dto.ActivityLaps;
import app.myono.dto.EffectiveTimeForm;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.ActivityQueryService;
import app.myono.service.TelemetryQueryService;
import app.myono.service.ActivityService;
import app.myono.service.DashboardService;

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
    /** Il Cestino (20/11): un allenamento eliminato ci passa, e si ripristina per trenta giorni. */
    private final app.myono.service.TrashService trash;

    public ActivityController(
            ActivityQueryService activityQueries,
            ActivityService activities,
            DashboardService dashboard,
            TelemetryQueryService telemetryQueries,
            CurrentUserProvider currentUserProvider,
            app.myono.service.TrashService trash) {
        this.trash = trash;
        this.activityQueries = activityQueries;
        this.activities = activities;
        this.dashboard = dashboard;
        this.telemetryQueries = telemetryQueries;
        this.currentUserProvider = currentUserProvider;
    }

    /**
     * «Guarda com'è andata», il bottone sotto il messaggio dopo un allenamento (01/12, {@code WorkoutCheers}): un indirizzo
     * fisso, come ogni bottone della chat, che porta all'ultimo allenamento di chi lo tocca - cercato adesso, per atleta - o
     * allo storico se non ce n'è (cancellato nel frattempo). Lo stesso schema di {@code /allenamento/aperto}.
     */
    @GetMapping("/allenamento/ultimo")
    public String lastWorkout() {
        return activities.lastWorkoutOf(currentUserProvider.get().id())
                .map(id -> "redirect:/activities/" + id).orElse("redirect:/sessions");
    }

    @GetMapping("/activities/{id}")
    public String detail(@PathVariable UUID id, @RequestParam(required = false) String dati,
            @RequestParam(required = false) String mappa, Model model) {
        CurrentUser user = currentUserProvider.get();
        ActivityDetail activity = activityQueries.detail(id, user.id());
        model.addAttribute("activity", activity);
        // Charts only make sense while the samples behind them exist, and they often do not: the
        // phone brings the summary only, and past the retention window a .FIT's samples are gone.
        // The page says so rather than showing an empty card.
        boolean detailed = telemetryQueries.hasDetailedData(id, user.id());
        model.addAttribute("hasDetailedData", detailed);
        // La dinamica di corsa (14/10), e se i grafici li ha ricostruiti il server dagli screenshot: la pagina lo dice.
        model.addAttribute("runningForm", activityQueries.runningForm(id, user.id()));
        model.addAttribute("chartsFromPhoto", detailed && telemetryQueries.isEstimate(id, user.id()));
        model.addAttribute("chartsPhoneOnly", detailed && !"STRENGTH".equals(activity.sportType())
                && telemetryQueries.isThePhonesAlone(id, user.id()));
        // The watch's lap table (25/09). Read after the ownership check above, and with the athlete
        // in the query too.
        ActivityLaps lapTable = activityQueries.laps(id, user.id());
        model.addAttribute("laps", lapTable);
        // «Carica foto o file .FIT» in fondo alla pagina (24/10, Luca: «Anche nella pagina dell'allenamento»): ?dati apre il
        // suo foglio, come sulla home.
        model.addAttribute("openSheet", DashboardController.addDataSheet(dati));
        // «Muscoli al lavoro» (10/12): only for a gym workout done here, through the session behind the activity.
        if (muscleWork != null) {
            muscleWork.ofActivity(user.id(), id).ifPresent(map -> model.addAttribute("muscleMap", map));
        }
        WorkoutSessionController.openMuscleMap(model, mappa);
        return "activity/detail";
    }

    /** Injected by setter, like the map on the workout page: the hand-built controllers of the tests draw none. */
    private app.myono.service.MuscleWork muscleWork;

    @org.springframework.beans.factory.annotation.Autowired
    void setMuscleWork(app.myono.service.MuscleWork muscleWork) {
        this.muscleWork = muscleWork;
    }

    /**
     * The effective time, from the activity page (Davide, 25/09).
     *
     * <p>Three boxes - hours, minutes, seconds - and all three empty is going back to the device's
     * time. Read as text, in the one form the page and the server share ({@link EffectiveTimeForm}),
     * and then {@link ActivityService#setEffectiveTime} for more than zero and no more than the elapsed
     * time, on this athlete's activity only.
     *
     * <p><b>A refusal comes back to its card as it was typed</b> (26/09, cut 5, D2): the sentence in
     * {@code timeError}, the three boxes in {@code timeTyped}, and the anchor of the card, which is
     * where the browser without a script lands; with the script the sentence carries
     * {@code data-arrive-here}. It used to be a flash at the top of the page, 248 points above the
     * screen, with the boxes empty - and «5.0» in a numeric box was a 404, the controller reading
     * integers Spring cannot convert from that. The saved time is still the notice at the top, which
     * appears and fades wherever the page is.
     */
    @PostMapping("/activities/{id}/time")
    public String setEffectiveTime(@PathVariable UUID id,
            @RequestParam(name = "hours", required = false) String hours,
            @RequestParam(name = "minutes", required = false) String minutes,
            @RequestParam(name = "seconds", required = false) String seconds,
            RedirectAttributes redirectAttributes) {
        CurrentUser user = currentUserProvider.get();
        EffectiveTimeForm typed = new EffectiveTimeForm(hours, minutes, seconds);
        if (!typed.readable()) {
            return refuse(id, typed, "activity.time.boxes", redirectAttributes);
        }
        ActivityService.TimeCorrection result = activities.setEffectiveTime(user.id(), id, typed.totalSeconds());
        if (result == ActivityService.TimeCorrection.OUT_OF_RANGE) {
            return refuse(id, typed, "activity.time.refused", redirectAttributes);
        }
        // The pace and the load moved: every figure built on them is stale.
        dashboard.invalidate(user.id());
        redirectAttributes.addFlashAttribute("successKey",
                result == ActivityService.TimeCorrection.SAVED ? "activity.time.saved" : "activity.time.cleared");
        return "redirect:/activities/" + id;
    }

    /** Back to the card of the time, with the sentence and what was typed, cut to the boxes' size. */
    private static String refuse(UUID id, EffectiveTimeForm typed, String key, RedirectAttributes redirect) {
        redirect.addFlashAttribute("timeError", key);
        redirect.addFlashAttribute("timeTyped", typed.forTheFlash());
        return "redirect:/activities/" + id + "#tempo";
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
        // Dal Cestino (20/11): copiato, poi eliminato come prima; la frase con «Ripristina» la disegna il layout.
        UUID kept = trash.throwAwayActivity(user.id(), id)
                .orElseThrow(() -> new app.myono.exception.NotFoundException("No activity " + id + " for this user"));
        dashboard.invalidate(user.id());
        redirectAttributes.addFlashAttribute("trashedId", kept);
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
