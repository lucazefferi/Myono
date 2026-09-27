package app.hybrx.controller;

import app.hybrx.service.strava.StravaProperties;
import app.hybrx.service.strava.StravaSubscription;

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
 * Where an athlete connects the accounts their workouts arrive from.
 *
 * <p>This page exists because the Strava card left the dashboard. It used to be a full screen of
 * synchronisation state — last sync, "sync now", "disconnect", "configure in Strava" — on the page
 * an athlete opens several times a day to find out what to do today. Connecting an account is a
 * setup task: done once, then forgotten, and worth exactly one line on the home saying whether it
 * is on.
 *
 * <p>It is deliberately its own route rather than a section of {@code /import}. The two answer
 * different questions — "how do my workouts get in automatically" against "how do I push these
 * files in by hand" — and the menu has pointed at "Connections" as a destination all along. It is
 * also where the other providers of #36 (Garmin, Apple, Google) will go, and a page with one card
 * on it today is the shape that takes a second card without a rewrite.
 */
@Controller
public class ConnectionsController {

    @org.springframework.beans.factory.annotation.Value("${app.health.enabled:false}")
    private boolean healthEnabled;

    private final StravaProperties stravaProperties;
    private final StravaSubscription stravaSubscription;
    private final CurrentAthlete athlete;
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

    public ConnectionsController(StravaProperties stravaProperties,
            StravaSubscription stravaSubscription, CurrentAthlete athlete,
            app.hybrx.service.HealthConsentService healthConsent,
            app.hybrx.security.CurrentUserProvider currentUser,
            app.hybrx.service.HealthSleepService sleep,
            app.hybrx.service.HealthStepsService steps,
            PhoneImports phoneImports, RateLimiter limiter) {
        this.sleep = sleep;
        this.steps = steps;
        this.phoneImports = phoneImports;
        this.limiter = limiter;
        this.stravaProperties = stravaProperties;
        this.stravaSubscription = stravaSubscription;
        this.athlete = athlete;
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
        model.addAttribute("stravaEnabled", stravaProperties.enabled());
        model.addAttribute("stravaConnection", athlete.stravaConnection());
        // Whether Strava is pushing, which otherwise only the server log knows. An athlete whose
        // workouts only arrive when they press a button cannot tell that from a quiet week, and
        // the setting that turns pushing on is the operator's, not theirs.
        model.addAttribute("stravaPushActive", stravaSubscription.registered());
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

    /**
     * The Strava card on its own, re-rendered by its own polling while a sync runs.
     *
     * <p>The server decides when the polling stops: the fragment only carries {@code hx-get} and
     * {@code hx-trigger} while a sync is believed to be running (SYNCING and younger than the
     * cooldown — see {@code StravaConnection#syncInProgress}), so the browser stops asking as soon
     * as the card comes back settled, and a row stranded by a dead worker cannot keep every open
     * page polling for ever.
     */
    @GetMapping("/connections/strava-fragment")
    public String stravaFragment(Model model) {
        model.addAttribute("stravaEnabled", stravaProperties.enabled());
        model.addAttribute("stravaConnection", athlete.stravaConnection());
        model.addAttribute("stravaPushActive", stravaSubscription.registered());
        return "fragments/strava-card :: stravaCard";
    }
}
