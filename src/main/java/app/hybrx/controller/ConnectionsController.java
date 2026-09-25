package app.hybrx.controller;

import app.hybrx.service.strava.StravaProperties;
import app.hybrx.service.strava.StravaSubscription;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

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

    public ConnectionsController(StravaProperties stravaProperties,
            StravaSubscription stravaSubscription, CurrentAthlete athlete,
            app.hybrx.service.HealthConsentService healthConsent,
            app.hybrx.security.CurrentUserProvider currentUser,
            app.hybrx.service.HealthSleepService sleep) {
        this.sleep = sleep;
        this.stravaProperties = stravaProperties;
        this.stravaSubscription = stravaSubscription;
        this.athlete = athlete;
        this.healthConsent = healthConsent;
        this.currentUser = currentUser;
    }

    @GetMapping("/connections")
    public String connections(Model model) {
        model.addAttribute("healthEnabled", healthEnabled);
        // A cosa ha acconsentito e quando ognuna delle due letture e' arrivata l'ultima volta. Il
        // primo decide se il prossimo tocco deve passare dalla conferma; il secondo e' la riga che
        // lo dice e il paragone che fa la sincronizzazione all'apertura - senza, rileggerebbe a
        // ogni apertura: gratis per noi, non per la batteria di chi ci sta davanti.
        model.addAttribute("healthConsent", healthConsent.state(currentUser.get().id()));
        // La media del sonno sui dodici mesi che si tengono (Davide, 25/09, S-188): una query sola,
        // e niente a pilota spento. Scritta dal server sopra alla tabella delle notti, che invece
        // disegna lo script.
        model.addAttribute("sleepAverage", sleep.yearAverage(currentUser.get().id()).orElse(null));
        model.addAttribute("stravaEnabled", stravaProperties.enabled());
        model.addAttribute("stravaConnection", athlete.stravaConnection());
        // Whether Strava is pushing, which otherwise only the server log knows. An athlete whose
        // workouts only arrive when they press a button cannot tell that from a quiet week, and
        // the setting that turns pushing on is the operator's, not theirs.
        model.addAttribute("stravaPushActive", stravaSubscription.registered());
        return "connections/index";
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
