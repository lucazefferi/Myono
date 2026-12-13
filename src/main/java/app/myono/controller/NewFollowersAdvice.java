package app.myono.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import app.myono.security.CurrentUserProvider;
import app.myono.service.PeopleService;

/**
 * The new followers on the bottom bar's menu icon and beside «Follower» in the drawer (13/12, Luca: «una notifica in basso a dx sulla
 * icona profilo, per ogni nuovo follower»): how many followed since «Follower» was last opened. An advice, like
 * {@link CoachUnreadAdvice}, because the bottom bar is on every page; one read on the index of the followed, nothing for an
 * HTMX request or for whoever is not signed in. «Follower» puts it out itself, after seeing them.
 */
@ControllerAdvice(annotations = Controller.class)
public class NewFollowersAdvice {

    private final CurrentUserProvider currentUser;
    private final PeopleService people;

    public NewFollowersAdvice(CurrentUserProvider currentUser, PeopleService people) {
        this.currentUser = currentUser;
        this.people = people;
    }

    @ModelAttribute("newFollowers")
    public int newFollowers(jakarta.servlet.http.HttpServletRequest request) {
        if (request != null && request.getHeader("HX-Request") != null) {
            return 0;
        }
        return currentUser.find().map(user -> people.newFollowers(user.id())).orElse(0);
    }
}
