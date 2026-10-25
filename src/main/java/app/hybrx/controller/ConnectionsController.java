package app.hybrx.controller;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.hybrx.service.PhoneImports;
import app.hybrx.util.RateLimiter;

/**
 * Where an athlete connects the phone their workouts, steps and sleep arrive from.
 *
 * <p>Connecting is a setup task: done once, then forgotten, and worth exactly one line on the home
 * saying whether it is on. It is deliberately its own route rather than a section of {@code /import}:
 * the two answer different questions — "how do my workouts get in automatically" against "how do I
 * push these files in by hand". Strava had a card here until 19/10, when it left the application.
 */
@Controller
public class ConnectionsController {

    @org.springframework.beans.factory.annotation.Value("${app.health.enabled:false}")
    private boolean healthEnabled;

    private final app.hybrx.service.HealthConsentService healthConsent;
    private final app.hybrx.security.CurrentUserProvider currentUser;
    private final app.hybrx.service.HealthSleepService sleep;
    private final app.hybrx.service.HealthStepsService steps;
    private final PhoneImports phoneImports;
    private final RateLimiter limiter;

    /**
     * How many erasures of the phone's data an athlete may ask for in a minute. Erasing a thousand
     * workouts is not free, and a page that is not the app does not need more than a few.
     */
    static final int ERASURES_PER_MINUTE = 5;

    public ConnectionsController(app.hybrx.service.HealthConsentService healthConsent,
            app.hybrx.security.CurrentUserProvider currentUser,
            app.hybrx.service.HealthSleepService sleep,
            app.hybrx.service.HealthStepsService steps,
            PhoneImports phoneImports, RateLimiter limiter) {
        this.sleep = sleep;
        this.steps = steps;
        this.phoneImports = phoneImports;
        this.limiter = limiter;
        this.healthConsent = healthConsent;
        this.currentUser = currentUser;
    }

    /**
     * The page, and the sheets the server can open on it, because without a script their commands are
     * links: {@code ?elimina-dati} opens «Elimina i dati importati» (taglio 9, D5, 27/09), {@code ?dati}
     * «I dati letti» (the redesign, same day).
     */
    @GetMapping("/connections")
    public String connections(@RequestParam Map<String, String> asked, Model model) {
        UUID userId = currentUser.get().id();
        model.addAttribute("healthEnabled", healthEnabled);
        // Whether there is anything the phone sent, or a consent of any text, to erase: the row
        // «Elimina i dati importati» shows then, with the pilot on or off. It showed only with a consent
        // to the text of today, and data read before V91 or under the text of before could not be
        // erased from the page (D5, and the critica, E5).
        boolean somethingToErase = phoneImports.somethingToErase(userId);
        model.addAttribute("phoneDataToErase", somethingToErase);
        boolean eraseAsked = asked.containsKey("elimina-dati") || model.getAttribute("healthEraseError") != null;
        addWhatWasRead(userId, model);
        model.addAttribute("openSheet", somethingToErase && eraseAsked ? "elimina-dati"
                : healthEnabled && asked.containsKey("dati") ? "dati" : null);
        // A cosa ha acconsentito e quando ognuna delle due letture e' arrivata l'ultima volta. Il
        // primo decide se il prossimo tocco deve passare dalla conferma; il secondo e' la riga che
        // lo dice e il paragone che fa la sincronizzazione all'apertura - senza, rileggerebbe a
        // ogni apertura: gratis per noi, non per la batteria di chi ci sta davanti.
        model.addAttribute("healthConsent", healthConsent.state(userId));
        // Le letture spente da «I tuoi consensi» (23/10), che la lettura salta.
        model.addAttribute("phoneReadsOff", healthConsent.switchedOffIds(userId));
        // Cosa legge «Sincronizza», elencato sotto il bottone (25/10): le letture concesse e accese. Nessuna, il bottone è
        // spento e la riga manda a «I tuoi consensi»; non tutte, la riga dice dove si accende il resto.
        model.addAttribute("phoneSyncs", healthConsent.readable(userId));
        return "connections/index";
    }

    /**
     * «Elimina i dati importati», as a real form (taglio 9, D5, 27/09).
     *
     * <p>It was a {@code type=button} calling {@code fetch(DELETE)}: without a script, tapped, it did
     * nothing, and a withdrawal of an article 9 consent depended on a script loading. Now it is a POST
     * with its token, from a sheet the server can also send open, and a redirect with the sentence; the
     * same with a script and without. It is the only erasure: the API ({@code DELETE /api/health/imports})
     * went with T9-D7 (27/09), no page and no app called it.
     *
     * <p>No password: withdrawing has to be as easy as giving (V91, GDPR art. 7(3)). No pilot flag
     * either: erasing reads nothing and costs nothing ({@link PhoneImports}). A limit per athlete,
     * because erasing a thousand workouts is not free. The read this session had open goes with it.
     */
    @PostMapping("/connections/phone/erase")
    public String erasePhoneData(HttpSession session, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        if (!limiter.tryConsumeFor(userId, "phone-erase", ERASURES_PER_MINUTE, Duration.ofMinutes(1))) {
            redirect.addFlashAttribute("healthEraseError", "health.erase.tooMany");
            return "redirect:/connections?elimina-dati=true#elimina-dati";
        }
        HealthSyncController.forgetTheRead(session);
        phoneImports.eraseAll(userId);
        redirect.addFlashAttribute("healthErased", true);
        return "redirect:/connections";
    }

    /**
     * What the phone has read, drawn by the server: the steps of the last day, the sleep of the twelve
     * months (Davide, 25/09, S-188), and the rows behind «Vedi i dati letti» - fourteen of each, the two
     * sources never added together (taglio 9, 27/09).
     *
     * <p>They were two tables the script drew after two requests at every opening of the page, three
     * screens long at 360. Three reads by index, only on this page and only with the pilot on: with it
     * off there is nothing to read, and the page says nothing about it.
     */
    private void addWhatWasRead(UUID userId, Model model) {
        if (!healthEnabled) {
            return;
        }
        model.addAttribute("healthSteps", steps.recent(userId));
        model.addAttribute("healthNights", sleep.recent(userId));
        model.addAttribute("sleepAverage", sleep.yearAverage(userId).orElse(null));
    }

    /**
     * The block of what was read, on its own: the script asks for it after a read has gone through and
     * puts it in place of the one on the page ({@code [data-health-read]}), so the new day is there
     * without a reload and no row is built in JavaScript. A 404 with the pilot off, like the rest of it.
     */
    @GetMapping("/connections/phone-fragment")
    public String phoneFragment(Model model) {
        if (!healthEnabled) {
            throw new app.hybrx.exception.NotFoundException("Health sync is off");
        }
        addWhatWasRead(currentUser.get().id(), model);
        return "fragments/health-read :: read";
    }
}
