package app.hybrx.controller;

import java.time.DayOfWeek;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.hybrx.dto.BodyWeightField;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.UserService;
import app.hybrx.service.WeightLogService;

/**
 * The scales: one number in, and what the numbers have been doing.
 *
 * <p>A page of its own rather than a card on the dashboard. Weighing in is a thing done once a week
 * before breakfast, not something read while looking at a training chart — and the dashboard is the
 * screen this batch of work is meant to be shortening, not lengthening. It is in the drawer and
 * linked from the profile, where the weight already is.
 *
 * <p>No method takes a user id from the request: it comes from the security context every time, and
 * every query underneath carries it (spec §7.6).
 */
@Controller
public class WeightController {

    private final WeightLogService weights;
    private final UserService users;
    private final CurrentUserProvider currentUser;

    public WeightController(WeightLogService weights, UserService users,
            CurrentUserProvider currentUser) {
        this.weights = weights;
        this.users = users;
        this.currentUser = currentUser;
    }

    @GetMapping("/weight")
    public String page(Model model) {
        UUID userId = currentUser.get().id();
        model.addAttribute("trend", weights.trendFor(userId));
        model.addAttribute("weightHistory", weights.history(userId));
        model.addAttribute("weightReminderDays", weights.reminderDays(userId));
        // Il peso obiettivo, che vive negli obiettivi e si legge qui: "nella pagina peso ci deve
        // essere un collegamento rapido al peso target". Chi arriva da questa pagina ci arriva per
        // guardare un numero, e il numero da solo non dice se ci si sta avvicinando - quello lo dice
        // il confronto con dove si vuole arrivare. Null quando non se n'e' scelto uno, e in quel
        // caso la riga invita a sceglierlo invece di sparire: e' l'unico posto dove ci si accorge
        // che manca.
        model.addAttribute("targetWeightKg", users.getGoalsForm(userId).getTargetWeightKg());
        return "weight/index";
    }

    /** Saves the days of the week on which the home reminds the athlete to weigh in. */
    @PostMapping("/weight/reminders")
    public String reminders(
            @RequestParam(value = "days", required = false) Set<DayOfWeek> days,
            RedirectAttributes redirect) {
        weights.saveReminderDays(currentUser.get().id(), days);
        redirect.addFlashAttribute("weightReminderSaved", true);
        return "redirect:/weight#weight-reminders";
    }

    /**
     * Records today's weight.
     *
     * <p>A plain form post and a redirect, not an HTMX swap. There is nothing here to keep in place:
     * the whole page is about this one number, and after typing it the athlete wants to see the chart
     * with it in.
     *
     * <p><b>Il peso arriva come testo</b> (26/09, taglio 6): il campo è di testo con la virgola, e il
     * server controlla la sua forma ({@link BodyWeightField}) prima di leggerlo. Era un
     * {@code BigDecimal}, e «abc» diventava un errore di conversione, cioè la pagina «Non trovato»; e
     * «٦٢» o «+62», che il campo non lascia partire, passavano. Quello che non si legge è rifiutato con
     * {@code weight.error.unreadable} e non scrive niente; la scala resta del servizio. Un rifiuto
     * torna con quello che era stato scritto ({@code weightTyped}, tagliato come chiede S-201) e con la
     * frase accanto al campo.
     *
     * @param weightKg what they typed; the service refuses anything outside a human range
     */
    @PostMapping("/weight")
    public String record(@RequestParam(value = "weightKg", required = false) String weightKg,
            RedirectAttributes redirect) {
        String errorKey = BodyWeightField.unreadable(weightKg)
                ? "weight.error.unreadable"
                : weights.record(currentUser.get().id(), BodyWeightField.parse(weightKg));
        if (errorKey != null) {
            redirect.addFlashAttribute("weightError", errorKey);
            redirect.addFlashAttribute("weightTyped", BodyWeightField.forTheFlash(weightKg));
            return "redirect:/weight#weight-entry";
        }
        return "redirect:/weight";
    }
}
