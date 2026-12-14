package app.myono.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import jakarta.servlet.http.HttpServletRequest;

import app.myono.dto.NoticeCounts;
import app.myono.service.NoticeService;
import app.myono.security.CurrentUserProvider;

/**
 * The new flames and followers on the top bar's flame, which every page draws (14/12, Luca: «le notifiche [...] in alto a dx
 * sull'icona del profilo, che diventa icona fiammella»). An advice like {@link CoachUnreadAdvice}: one read on two indexes,
 * nothing for an HTMX request or for whoever is not signed in. «Notifiche» puts them out itself, after seeing them.
 */
@ControllerAdvice(annotations = Controller.class)
public class NoticesAdvice {

    private final CurrentUserProvider currentUser;
    private final NoticeService notices;

    public NoticesAdvice(CurrentUserProvider currentUser, NoticeService notices) {
        this.currentUser = currentUser;
        this.notices = notices;
    }

    @ModelAttribute("notices")
    public NoticeCounts notices(HttpServletRequest request) {
        if (request != null && request.getHeader("HX-Request") != null) {
            return NoticeCounts.NONE;
        }
        return currentUser.find().map(user -> notices.counts(user.id())).orElse(NoticeCounts.NONE);
    }
}
