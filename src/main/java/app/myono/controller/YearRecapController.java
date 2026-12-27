package app.myono.controller;

import java.util.OptionalInt;
import java.util.UUID;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import app.myono.dto.AthleteNow;
import app.myono.dto.YearRecap;
import app.myono.security.CurrentUserProvider;
import app.myono.service.YearRecapService;

/**
 * «Il tuo 2026» (27/12), the page the card of the Home opens. It closes with the card: past the season the heart series of
 * the first months are gone, and the year would be told short.
 */
@Controller
public class YearRecapController {

    private final YearRecapService recaps;
    private final CurrentUserProvider currentUser;
    private final CurrentAthlete athlete;

    public YearRecapController(YearRecapService recaps, CurrentUserProvider currentUser, CurrentAthlete athlete) {
        this.recaps = recaps;
        this.currentUser = currentUser;
        this.athlete = athlete;
    }

    /** The stories of the year, full screen; the Home outside the season, or with too few workouts to tell. */
    @GetMapping("/resoconto/anno")
    public String year(Model model) {
        UUID userId = currentUser.get().id();
        AthleteNow now = athlete.now();
        OptionalInt told = YearRecapService.yearToldOn(now.today());
        if (told.isEmpty() || !recaps.enough(userId, told.getAsInt(), now.zone())) {
            return "redirect:/dashboard";
        }
        YearRecap recap = recaps.of(userId, now);
        model.addAttribute("recap", recap);
        model.addAttribute("stories", recap.stories());
        model.addAttribute("fullScreen", true);
        return "recap/year";
    }
}
