package app.hybrx.controller;

import java.util.Locale;
import java.util.UUID;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import app.hybrx.dto.HistoryRow;
import app.hybrx.exception.NotFoundException;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.StoryCardService;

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
 * athlete comes from the security context, and the kind is matched against two literals rather
 * than trusted, so neither half of the address can be steered anywhere.
 */
@Controller
public class StoryController {

    /** What the two halves of the history list call themselves in a URL. */
    private static final String GYM = "session";
    private static final String IMPORTED = "activity";

    private final StoryCardService cards;
    private final CurrentUserProvider currentUserProvider;

    public StoryController(StoryCardService cards, CurrentUserProvider currentUserProvider) {
        this.cards = cards;
        this.currentUserProvider = currentUserProvider;
    }

    /**
     * The share sheet for one workout.
     *
     * <p>Rendered on request rather than sitting inside every row of the history page: the sheet
     * carries a canvas, a file picker and three mask choices, and twenty of them on a page would
     * be twenty times that markup for the one an athlete might open.
     */
    @GetMapping("/story/{kind}/{id}")
    public String sheet(@PathVariable String kind, @PathVariable UUID id,
            Locale locale, Model model) {
        CurrentUser user = currentUserProvider.get();
        model.addAttribute("card", cards.card(kindOf(kind), id, user.id(), locale));
        model.addAttribute("workoutId", id);
        return "fragments/story :: sheet";
    }

    /**
     * Which table the id belongs to.
     *
     * <p>An allow-list of two, and not {@code valueOf}: an unknown word has to end where an unknown
     * id ends — at "there is nothing here" — rather than at a 500 with an enum name in it.
     */
    private static HistoryRow.Kind kindOf(String kind) {
        if (GYM.equals(kind)) {
            return HistoryRow.Kind.GYM;
        }
        if (IMPORTED.equals(kind)) {
            return HistoryRow.Kind.ACTIVITY;
        }
        throw new NotFoundException("No such kind of workout to share");
    }
}
