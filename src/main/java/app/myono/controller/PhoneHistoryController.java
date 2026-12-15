package app.myono.controller;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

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

    public PhoneHistoryController(PhoneHistoryService history, HealthStepsService steps, HealthSleepService sleep,
            DailyEnergyService energy, CurrentUserProvider currentUser, CurrentAthlete athlete) {
        this.history = history;
        this.steps = steps;
        this.sleep = sleep;
        this.energy = energy;
        this.currentUser = currentUser;
        this.athlete = athlete;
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
            case SLEEP -> model.addAttribute("lastNight", sleep.latest(userId).orElse(null));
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
}
