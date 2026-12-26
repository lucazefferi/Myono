package app.myono.controller;

import java.util.Locale;
import java.util.UUID;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.myono.security.CurrentUserProvider;
import app.myono.service.TestCalibration;

/**
 * La proposta del passo dal risultato di un test (03/11, mock D): la carta in «Oggi», che arriva dopo la pagina come quella del
 * mattino, e i due verbi. Decide {@link TestCalibration}; qui si chiede e si risponde, con l'atleta della sessione.
 */
@Controller
public class TestProposalController {

    private final TestCalibration calibration;
    private final CurrentUserProvider currentUser;
    private final CurrentAthlete athlete;

    public TestProposalController(TestCalibration calibration, CurrentUserProvider currentUser, CurrentAthlete athlete) {
        this.calibration = calibration;
        this.currentUser = currentUser;
        this.athlete = athlete;
    }

    /** La carta, o la scatola vuota: senza un test da proporre non c'è niente. */
    @GetMapping("/proposte/test")
    public String card(Model model) {
        model.addAttribute("testProposal",
                calibration.pending(currentUser.get().id(), athlete.now().today()).orElse(null));
        return "fragments/test-proposal :: card";
    }

    /** «Applica»: il passo nuovo e i piani del test riscritti da oggi, o, per un test più lento, il test di nuovo in piano. */
    @PostMapping("/proposte/test/{resultId}/applica")
    public String apply(@PathVariable UUID resultId, Locale locale, RedirectAttributes redirect) {
        java.util.Optional<TestCalibration.Verdict> done = calibration.apply(currentUser.get().id(), resultId,
                athlete.now().today(), locale);
        if (done.isEmpty()) {
            redirect.addFlashAttribute("morningError", "testProposal.gone");
        } else {
            redirect.addFlashAttribute("successKey", done.get() == TestCalibration.Verdict.RETEST
                    ? "testProposal.done.retest" : "testProposal.done.applied");
        }
        return "redirect:/dashboard";
    }

    /** «Lascia com'è»: niente cambia, e la proposta non torna. */
    @PostMapping("/proposte/test/{resultId}/lascia")
    public String keep(@PathVariable UUID resultId, RedirectAttributes redirect) {
        boolean done = calibration.keep(currentUser.get().id(), resultId);
        redirect.addFlashAttribute(done ? "successKey" : "morningError", done ? "testProposal.done.kept" : "testProposal.gone");
        return "redirect:/dashboard";
    }
}
