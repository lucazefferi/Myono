package app.myono.controller;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.time.ZoneId;
import java.time.LocalTime;
import java.time.LocalDate;
import java.time.Duration;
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

    public PhoneHistoryController(PhoneHistoryService history, HealthStepsService steps, HealthSleepService sleep,
            DailyEnergyService energy, CurrentUserProvider currentUser, CurrentAthlete athlete,
            app.myono.service.DashboardService dashboard, app.myono.service.AthleteTouches touches) {
        this.history = history;
        this.steps = steps;
        this.sleep = sleep;
        this.energy = energy;
        this.currentUser = currentUser;
        this.athlete = athlete;
        this.dashboard = dashboard;
        this.touches = touches;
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
                model.addAttribute("canWriteSleep", sleep.canBeWritten(userId));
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
     * Last night's sleep, written by hand as the two times of it (02/01, Davide: «a che ora ti sei addormentato e a che ora ti sei
     * svegliato, e lo ricaviamo noi il tempo»), for the night the tile of the Home shows. Times that are not a night go back with
     * their sentence, and nothing is written.
     */
    @PostMapping("/salute/sonno/a-mano")
    public String sleepByHand(@RequestParam(value = "addormentato", required = false) String asleep,
            @RequestParam(value = "sveglio", required = false) String awake, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        AthleteNow now = athlete.now();
        LocalDate night = AthleteClock.dayOfEatingAt(now.moment());
        int slept = nightOf(asleep, awake, night, now.zone());
        if (slept <= 0 || slept > LONGEST_NIGHT) {
            redirect.addFlashAttribute("sleepErrorKey", "phone.history.sleep.hand.error");
        } else if (sleep.writeByHand(userId, night, slept, now.zone().getId(), Instant.now())) {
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

    /**
     * The minutes between the two times, the waking being on the day of the night: an hour after it was the evening before. On the
     * athlete's own clock, so the night the hour changes is counted right. Zero for anything that is not two times.
     */
    private static int nightOf(String asleep, String awake, LocalDate night, ZoneId zone) {
        try {
            LocalTime from = LocalTime.parse(asleep == null ? "" : asleep.strip());
            LocalTime to = LocalTime.parse(awake == null ? "" : awake.strip());
            LocalDate fellAsleep = from.isAfter(to) ? night.minusDays(1) : night;
            return (int) Duration.between(fellAsleep.atTime(from).atZone(zone), night.atTime(to).atZone(zone)).toMinutes();
        } catch (DateTimeParseException notATime) {
            return 0;
        }
    }
}
