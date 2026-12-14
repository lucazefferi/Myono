package app.myono.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

import app.myono.dto.Pages;
import app.myono.security.CurrentUserProvider;
import app.myono.service.FeedService;

/**
 * The feed of the home (14/12): its own address so that the tab fills when it is opened, the «Tutti / Seguiti» switch
 * and the pager answer in place. Without the script every link goes to the home with the tab open, which draws the feed
 * itself ({@code DashboardController}).
 */
@Controller
public class FeedController {

    private final FeedService feed;
    private final CurrentUserProvider currentUser;

    public FeedController(FeedService feed, CurrentUserProvider currentUser) {
        this.feed = feed;
        this.currentUser = currentUser;
    }

    /** One page of one view of the feed: the fragment for the tab, or the home with the tab open. */
    @GetMapping("/feed")
    public String page(@RequestParam(name = "vista", required = false) String view,
            @RequestParam(name = "pagina", required = false) String page,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model) {
        FeedService.View asked = FeedService.View.of(view);
        int number = Pages.read(page);
        if (htmx == null) {
            return "redirect:/dashboard?tab=feed&vista=" + asked.code() + (number > 0 ? "&pagina=" + number : "");
        }
        model.addAttribute("feed", feed.page(currentUser.get().id(), asked, number));
        return "fragments/feed :: feed";
    }
}
