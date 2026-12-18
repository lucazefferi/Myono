package app.myono.controller;

import java.util.Locale;
import java.util.UUID;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.MuscleWork;
import app.myono.service.StoryCardService;

/**
 * The card an athlete puts their own photograph behind and posts.
 *
 * <p><b>The photograph never arrives here.</b> This endpoint answers with the numbers and nothing
 * else; the picture is chosen, scaled and drawn entirely in the browser, and what comes out is
 * saved by the athlete from their own device. That is not a shortcut, it is the rule this
 * application already follows for every photograph except the profile picture — scanned schedules,
 * meals and body photos are read and thrown away — and a share feature that uploaded holiday
 * pictures to a server in order to draw a number on them would be the first exception.
 *
 * <p>A thin adapter, as every controller here is. Note that no endpoint accepts a user id: the
 * athlete comes from the security context, so changing the id in the address bar cannot reach
 * another person's workout.
 */
@Controller
public class StoryController {

    private final StoryCardService cards;
    private final CurrentUserProvider currentUserProvider;
    private final MuscleWork muscles;

    public StoryController(StoryCardService cards, CurrentUserProvider currentUserProvider, MuscleWork muscles) {
        this.cards = cards;
        this.currentUserProvider = currentUserProvider;
        this.muscles = muscles;
    }

    /**
     * The share sheet for one workout.
     *
     * <p>Rendered on request rather than sitting inside every session on the card: the sheet
     * carries a canvas, a file picker and three mask choices, and a day of three workouts would be
     * three times that markup for the one an athlete might open.
     */
    @GetMapping("/story/{id}")
    public String sheet(@PathVariable UUID id, Locale locale, Model model) {
        CurrentUser user = currentUserProvider.get();
        model.addAttribute("card", cards.card(id, user.id(), locale));
        // The figures of a gym workout made here (18/12, Luca: «anche l'anteprima silouette, doppia o solo fronte o solo
        // retro»): the same map as the card's preview, drawn on the canvas only if the athlete chooses it.
        model.addAttribute("muscles", muscles.ofActivity(user.id(), id).orElse(null));
        return "fragments/story :: sheet";
    }
}
