package app.myono.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import app.myono.dto.NoticeCounts;
import app.myono.dto.Pages;
import app.myono.service.NoticeService;
import app.myono.security.CurrentUserProvider;

/** «Notifiche» (14/12): the flames given to the athlete's workouts and the new followers, ten a page. */
@Controller
public class NoticeController {

    private final NoticeService notices;
    private final CurrentUserProvider currentUser;
    private final CurrentAthlete athlete;

    public NoticeController(NoticeService notices, CurrentUserProvider currentUser, CurrentAthlete athlete) {
        this.notices = notices;
        this.currentUser = currentUser;
        this.athlete = athlete;
    }

    /** The page; opening it sees the notices, so the flame on the top bar goes out on this very page. */
    @GetMapping("/notifiche")
    public String page(@RequestParam(name = "pagina", required = false) String page, Model model) {
        model.addAttribute("noticesPage", notices.page(currentUser.get().id(), Pages.read(page)));
        model.addAttribute("notices", NoticeCounts.NONE);
        model.addAttribute("noticeNow", athlete.now());
        return "notices/index";
    }
}
