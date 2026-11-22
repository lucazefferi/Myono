package app.myono.controller;

import java.time.DayOfWeek;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.myono.dto.WeightChart;
import app.myono.dto.BodyWeightField;
import app.myono.security.CurrentUserProvider;
import app.myono.service.UserService;
import app.myono.service.WeightLogService;

/**
 * The scales: one number in, and what the numbers have been doing.
 *
 * <p>A page of its own rather than a card on the dashboard. Weighing in is a thing done once a week
 * before breakfast, not something read while looking at a training chart — and the dashboard is the
 * screen this batch of work is meant to be shortening, not lengthening. It is in the drawer, linked
 * from the profile, where the weight already is, and from the home's weigh-in banner.
 *
 * <p>No method takes a user id from the request: it comes from the security context every time, and
 * every query underneath carries it (spec §7.6).
 */
@Controller
public class WeightController {

    private final WeightLogService weights;
    private final UserService users;
    private final CurrentUserProvider currentUser;
    private final CurrentAthlete athlete;

    public WeightController(WeightLogService weights, UserService users,
            CurrentUserProvider currentUser, CurrentAthlete athlete) {
        this.weights = weights;
        this.users = users;
        this.currentUser = currentUser;
        this.athlete = athlete;
    }

    /**
     * The scales, the mock's page 14 (taglio 6, 26/09): today's card, the chart, and the settings as rows,
     * with «Registra il peso» under the title opening the sheet 14b.
     *
     * <p><b>The sheets the server opens.</b> {@code ?pesa} opens «Pesati oggi» and {@code ?promemoria} the
     * reminder days, because without a script their commands are links; a refused weigh-in comes back to
     * its sheet from the flash. One at a time, the refusal's first. The home's weigh-in banner links here
     * with {@code ?pesa}.
     */
    @GetMapping("/weight")
    public String page(@RequestParam Map<String, String> asked, Model model) {
        UUID userId = currentUser.get().id();
        model.addAttribute("trend", weights.trendFor(userId));
        // Il periodo del grafico (22/11): ?periodo=30|90|180|all, e 30 giorni per tutto il resto.
        model.addAttribute("weightHistory", weights.history(userId, WeightChart.Range.from(asked.get("periodo"))));
        Set<DayOfWeek> days = weights.reminderDays(userId);
        model.addAttribute("weightReminderDays", days);
        // In the week's order, for the row that says them short: «Lun, Gio».
        model.addAttribute("weightReminderList", days.stream().sorted().toList());
        // Il peso obiettivo, che vive negli obiettivi e si legge qui: "nella pagina peso ci deve
        // essere un collegamento rapido al peso target". Chi arriva da questa pagina ci arriva per
        // guardare un numero, e il numero da solo non dice se ci si sta avvicinando - quello lo dice
        // il confronto con dove si vuole arrivare. Null quando non se n'e' scelto uno, e in quel
        // caso la riga lo dice invece di sparire: e' l'unico posto dove ci si accorge che manca.
        model.addAttribute("targetWeightKg", users.getGoalsForm(userId).getTargetWeightKg());
        // Today where the athlete is: «Oggi» over a reading of today, «Ultima pesata · 25/09» over an
        // older one, and the date in the sheet.
        model.addAttribute("weightToday", athlete.now().today());
        String open = null;
        if (model.getAttribute("weightError") != null || asked.containsKey("pesa")) {
            open = "pesa";
        } else if (asked.containsKey("promemoria")) {
            open = "promemoria";
        }
        model.addAttribute("openSheet", open);
        return "weight/index";
    }

    /**
     * Saves the days of the week on which the home reminds the athlete to weigh in, and goes back to the
     * row that says them ({@code #impostazioni}), under the sentence that they were saved.
     */
    @PostMapping("/weight/reminders")
    public String reminders(
            @RequestParam(value = "days", required = false) Set<DayOfWeek> days,
            RedirectAttributes redirect) {
        weights.saveReminderDays(currentUser.get().id(), days);
        redirect.addFlashAttribute("weightReminderSaved", true);
        return "redirect:/weight#impostazioni";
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
     * torna con quello che era stato scritto ({@code weightTyped}, tagliato come chiede S-201) nel foglio
     * «Pesati oggi», riaperto ({@code ?pesa}), con la frase dentro.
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
            return "redirect:/weight?pesa=true#pesa";
        }
        return "redirect:/weight";
    }
}
