package app.myono.controller;

import java.util.UUID;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.myono.security.CurrentUserProvider;
import app.myono.service.StrengthTestLoads;

/**
 * I carichi nuovi dal test di forza, nella seduta in corso di una scheda (03/11): la carta arriva dopo la pagina, sopra al
 * tracker, e i due verbi tornano alla seduta. Decide {@link StrengthTestLoads}.
 */
@Controller
public class StrengthTestLoadsController {

    private final StrengthTestLoads loads;
    private final CurrentUserProvider currentUser;
    private final CurrentAthlete athlete;

    public StrengthTestLoadsController(StrengthTestLoads loads, CurrentUserProvider currentUser, CurrentAthlete athlete) {
        this.loads = loads;
        this.currentUser = currentUser;
        this.athlete = athlete;
    }

    @GetMapping("/sessions/{sessionId}/carichi-test")
    public String card(@PathVariable UUID sessionId, Model model) {
        model.addAttribute("testLoads",
                loads.forSession(currentUser.get().id(), sessionId, athlete.now().today()).orElse(null));
        return "fragments/test-loads :: card";
    }

    @PostMapping("/sessions/{sessionId}/carichi-test/applica")
    public String apply(@PathVariable UUID sessionId, RedirectAttributes redirect) {
        if (loads.apply(currentUser.get().id(), sessionId, athlete.now().today())) {
            redirect.addFlashAttribute("successKey", "testLoads.done.applied");
        }
        return "redirect:/sessions/" + sessionId;
    }

    /** La carta della Home: cosa ha fatto il test di forza (26/11, proposta B), o la scatola vuota. */
    @GetMapping("/proposte/forza")
    public String summary(Model model) {
        model.addAttribute("strengthSummary", loads.summary(currentUser.get().id(), athlete.now().today()).orElse(null));
        return "fragments/test-loads :: summary";
    }

    /** La proposta sulla pagina della scheda (26/11, proposta C). */
    @GetMapping("/plans/{planId}/carichi-test")
    public String planCard(@PathVariable UUID planId, Model model) {
        model.addAttribute("testLoads", loads.forPlan(currentUser.get().id(), planId, athlete.now().today()).orElse(null));
        return "fragments/test-loads :: planCard";
    }

    @PostMapping("/plans/{planId}/carichi-test/applica")
    public String applyToPlan(@PathVariable UUID planId, RedirectAttributes redirect) {
        if (loads.applyToPlan(currentUser.get().id(), planId, athlete.now().today())) {
            redirect.addFlashAttribute("successKey", "testLoads.done.applied");
        }
        return "redirect:/plans/" + planId;
    }

    @PostMapping("/plans/{planId}/carichi-test/lascia")
    public String keepForPlan(@PathVariable UUID planId, RedirectAttributes redirect) {
        if (loads.keepForPlan(currentUser.get().id(), planId, athlete.now().today())) {
            redirect.addFlashAttribute("successKey", "testLoads.done.kept");
        }
        return "redirect:/plans/" + planId;
    }

    @PostMapping("/sessions/{sessionId}/carichi-test/lascia")
    public String keep(@PathVariable UUID sessionId, RedirectAttributes redirect) {
        if (loads.keep(currentUser.get().id(), sessionId, athlete.now().today())) {
            redirect.addFlashAttribute("successKey", "testLoads.done.kept");
        }
        return "redirect:/sessions/" + sessionId;
    }
}
