package app.myono.controller;

import java.time.Instant;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.myono.dto.AthleteNow;
import app.myono.dto.DailyEnergy;
import app.myono.dto.PhoneHistoryView;
import app.myono.model.PhoneFigure;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteClock;
import app.myono.service.DailyEnergyService;
import app.myono.service.HealthSleepService;
import app.myono.service.HealthStepsService;
import app.myono.service.PhoneHistoryService;

/**
 * L'andamento di calorie, passi, sonno, battito a riposo e HRV: la pagina che si apre toccando la loro casella della home
 * (23/10; il cuore dal 09/12, dalle pastiglie).
 *
 * <p>In cima il numero di oggi, lo stesso della casella e letto allo stesso modo (il giorno che comincia alle 04:00,
 * l'ultima notte, la giornata bruciata di {@link DailyEnergyService}); poi le medie e la curva di
 * {@link PhoneHistoryService}. Le tre pagine si passano dalle pastiglie in cima, senza tornare alla home.
 */
@Controller
public class PhoneHistoryController {

    private final PhoneHistoryService history;
    private final HealthStepsService steps;
    private final HealthSleepService sleep;
    private final DailyEnergyService energy;
    private final CurrentUserProvider currentUser;
    private final CurrentAthlete athlete;
    private final app.myono.service.DashboardService dashboard;
    private final app.myono.service.AthleteTouches touches;
    private final app.myono.repository.HealthConsentRepository consents;

    public PhoneHistoryController(PhoneHistoryService history, HealthStepsService steps, HealthSleepService sleep,
            DailyEnergyService energy, CurrentUserProvider currentUser, CurrentAthlete athlete,
            app.myono.service.DashboardService dashboard, app.myono.service.AthleteTouches touches,
            app.myono.repository.HealthConsentRepository consents) {
        this.history = history;
        this.steps = steps;
        this.sleep = sleep;
        this.energy = energy;
        this.currentUser = currentUser;
        this.athlete = athlete;
        this.dashboard = dashboard;
        this.touches = touches;
        this.consents = consents;
    }

    /**
     * {@code /salute/calorie}, {@code /salute/passi}, {@code /salute/sonno}, {@code /salute/battito}, {@code /salute/hrv};
     * un'altra parola è una pagina che non c'è. Il periodo della curva è {@code ?vista=s|m|all}, i sette giorni senza o con
     * una parola che non conosce.
     */
    @GetMapping("/salute/{figure}")
    public String page(@PathVariable("figure") String slug,
            @RequestParam(value = "vista", required = false) String vista, Model model) {
        PhoneFigure figure = PhoneFigure.ofSlug(slug)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        UUID userId = currentUser.get().id();
        AthleteNow now = athlete.now();
        model.addAttribute("figure", figure);
        model.addAttribute("figures", PhoneFigure.values());
        PhoneHistoryView.Range range = PhoneHistoryView.Range.ofParam(vista);
        model.addAttribute("range", range);
        model.addAttribute("ranges", PhoneHistoryView.Range.values());
        model.addAttribute("history", history.of(userId, figure, now, range));
        switch (figure) {
            case STEPS -> model.addAttribute("todaySteps",
                    steps.forTheHome(userId, AthleteClock.dayOfEatingAt(now.moment())).orElse(null));
            case SLEEP -> {
                model.addAttribute("lastNight", sleep.latest(userId).orElse(null));
                model.addAttribute("tonight", AthleteClock.dayOfEatingAt(now.moment()));
                model.addAttribute("canWriteSleep", consents.state(userId).granted()
                        .contains(app.myono.repository.HealthConsentRepository.SLEEP));
            }
            case CALORIES -> {
                // Solo la giornata intera dal telefono: «bruciate in allenamento» è un altro numero, e questa pagina
                // parla di quello del telefono.
                DailyEnergy today = energy.today(userId, athlete.profile().orElse(null));
                model.addAttribute("energy", today.wholeDay() ? today : null);
            }
            case RESTING, HRV -> model.addAttribute("lastHeart", history.lastDay(userId, figure, now).orElse(null));
        }
        if (figure == PhoneFigure.SLEEP || figure == PhoneFigure.RESTING || figure == PhoneFigure.STEPS) {
            model.addAttribute("phoneShapes", history.shapes(userId, now));
            model.addAttribute("homeLines", history.homeLines(userId, now));
        }
        model.addAttribute("today", now.today());
        return "health/history";
    }

    /** The most a night can last, as the table says it. */
    private static final int LONGEST_NIGHT = 1200;

    /**
     * Last night's sleep, written by hand (02/01): hours and minutes, for the night the tile of the Home shows. A number that is
     * not a night goes back with its sentence, and nothing is written.
     */
    @PostMapping("/salute/sonno/a-mano")
    public String sleepByHand(@RequestParam(value = "ore", required = false) String hours,
            @RequestParam(value = "minuti", required = false) String minutes, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        AthleteNow now = athlete.now();
        int slept = nightOf(hours, minutes);
        if (slept <= 0 || slept > LONGEST_NIGHT) {
            redirect.addFlashAttribute("sleepErrorKey", "phone.history.sleep.hand.error");
        } else if (sleep.writeByHand(userId, AthleteClock.dayOfEatingAt(now.moment()), slept, now.zone().getId(), Instant.now())) {
            changed(userId);
        } else {
            redirect.addFlashAttribute("sleepErrorKey", "phone.history.sleep.hand.consent");
        }
        return "redirect:/salute/sonno";
    }

    /** Back to what the phone read. */
    @PostMapping("/salute/sonno/dal-telefono")
    public String sleepFromThePhone() {
        UUID userId = currentUser.get().id();
        sleep.forgetByHand(userId, AthleteClock.dayOfEatingAt(athlete.now().moment()));
        changed(userId);
        return "redirect:/salute/sonno";
    }

    /** The ring and the advice read the night: both start again from the new one. */
    private void changed(UUID userId) {
        dashboard.invalidate(userId);
        touches.touched(userId, Instant.now());
    }

    /** Minutes of the two boxes, an empty one being zero; -1 for anything that is not a time. */
    private static int nightOf(String hours, String minutes) {
        int h = box(hours, 24);
        int m = box(minutes, 59);
        return h < 0 || m < 0 ? -1 : h * 60 + m;
    }

    private static int box(String typed, int most) {
        String digits = typed == null ? "" : typed.strip();
        if (digits.isEmpty()) {
            return 0;
        }
        if (!digits.matches("[0-9]{1,2}")) {
            return -1;
        }
        int value = Integer.parseInt(digits);
        return value > most ? -1 : value;
    }
}
