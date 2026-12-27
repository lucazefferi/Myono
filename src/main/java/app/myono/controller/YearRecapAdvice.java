package app.myono.controller;

import java.util.OptionalInt;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import jakarta.servlet.http.HttpServletRequest;

import app.myono.dto.AthleteNow;
import app.myono.security.AdminAccounts;
import app.myono.security.CurrentUserProvider;
import app.myono.service.YearRecapService;

/**
 * The year whose recap is ready, for its card on the Home and its entry in the menu, which every page draws until 15 January
 * (27/12, Luca: «devo poter rivedere il mio wrapped quando voglio»). For the admins alone for now,
 * as {@link YearRecapController} answers. The day is asked first: outside the season it reads nothing, and in it the answer is
 * kept in memory.
 */
@ControllerAdvice(annotations = Controller.class)
public class YearRecapAdvice {

    private final CurrentUserProvider currentUser;
    private final CurrentAthlete athlete;
    private final YearRecapService recaps;
    private final AdminAccounts admins;

    public YearRecapAdvice(CurrentUserProvider currentUser, CurrentAthlete athlete, YearRecapService recaps,
            AdminAccounts admins) {
        this.currentUser = currentUser;
        this.athlete = athlete;
        this.recaps = recaps;
        this.admins = admins;
    }

    /** Null when there is nothing to tell, for an HTMX request and for whoever is not signed in. */
    @ModelAttribute("yearRecap")
    public Integer yearRecap(HttpServletRequest request) {
        if (request.getHeader("HX-Request") != null) {
            return null;
        }
        return currentUser.find().map(user -> {
            AthleteNow now = athlete.now();
            OptionalInt told = YearRecapService.yearToldOn(now.today());
            return told.isPresent() && admins.isAdmin(user.id())
                    && recaps.enough(user.id(), told.getAsInt(), now.zone()) ? told.getAsInt() : null;
        }).orElse(null);
    }
}
