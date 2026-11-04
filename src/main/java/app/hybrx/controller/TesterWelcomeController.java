package app.hybrx.controller;

import java.time.Instant;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.AthleteClock;
import app.hybrx.service.UserService;

/**
 * Il messaggio del test, dopo l'onboarding (04/11, DA-FARE §67).
 *
 * <p>Luca: <i>«deve essere un messaggio che c'è solo quello, nessuna barra, e deve essere immediatamente dopo aver finito
 * l'onboarding [...] si legge tutto, metti una spunta alla fine con scritto ho letto e accetto le condizioni. A quel punto poi
 * si apre l'app»</i>. Ci porta {@link OnboardingGate} finché la spunta non c'è; dopo, la pagina si rilegge dal menu, con la data
 * dell'accettazione al posto della spunta. Le parti che cambiano con il test - dove scrivere, l'account e l'hashtag, la fine, la
 * firma - vengono dall'ambiente, e una riga senza il suo valore non si scrive: un tester non deve leggere «[data]».
 */
@Controller
public class TesterWelcomeController {

    private final UserService users;
    private final CurrentUserProvider currentUser;
    private final AthleteClock clock;
    private final String contact;
    private final String instagram;
    private final String hashtag;
    private final String endsOn;
    private final String signed;

    public TesterWelcomeController(UserService users, CurrentUserProvider currentUser, AthleteClock clock,
            @Value("${app.tester.contact:}") String contact, @Value("${app.tester.instagram:}") String instagram,
            @Value("${app.tester.hashtag:}") String hashtag, @Value("${app.tester.ends-on:}") String endsOn,
            @Value("${app.tester.signed:}") String signed) {
        this.users = users;
        this.currentUser = currentUser;
        this.clock = clock;
        this.contact = contact;
        this.instagram = instagram;
        this.hashtag = hashtag;
        this.endsOn = endsOn;
        this.signed = signed;
    }

    /** La pagina, senza barre: si legge e basta. */
    @GetMapping("/il-test")
    public String page(Model model) {
        UUID userId = currentUser.get().id();
        model.addAttribute("fullScreen", true);
        // Il giorno dell'accettazione nel fuso dell'atleta, per chi la rilegge dal menu.
        model.addAttribute("acceptedOn", users.testerTermsAcceptedAt(userId)
                .map(moment -> moment.atZone(clock.zoneOf(userId)).toLocalDate()).orElse(null));
        model.addAttribute("testerContact", contact);
        model.addAttribute("testerInstagram", instagram);
        model.addAttribute("testerHashtag", hashtag);
        model.addAttribute("testerEndsOn", endsOn);
        model.addAttribute("testerSigned", signed);
        return "user/tester-welcome";
    }

    /**
     * La spunta. Senza la spunta - il campo arriva solo spuntato, e un invio senza vale «non ancora» - si torna sulla pagina
     * con la frase accanto alla casella; con la spunta si apre l'app.
     */
    @PostMapping("/il-test")
    public String accept(@RequestParam(required = false) String accetto, RedirectAttributes redirect) {
        if (!"si".equals(accetto)) {
            redirect.addFlashAttribute("testerError", "tester.accept.missing");
            return "redirect:" + OnboardingGate.TESTER_PAGE + "#accetto";
        }
        users.acceptTesterTerms(currentUser.get().id(), Instant.now());
        return "redirect:/dashboard";
    }
}
