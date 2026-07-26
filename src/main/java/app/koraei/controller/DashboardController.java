package app.koraei.controller;



import app.koraei.security.CurrentUser;
import app.koraei.security.CurrentUserProvider;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;


/**
 * Home screen after login (RF-09).
 *
 * <p>Currently a shell: the training-load, weekly-volume and coach-insight widgets arrive with the
 * analytics and AI phases, which need imported activities to have anything to show. What exists
 * today is the authenticated entry point the rest of the app hangs off.
 */
@Controller
public class DashboardController {

    private final CurrentUserProvider currentUserProvider;

    public DashboardController(CurrentUserProvider currentUserProvider) {
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping({"/", "/dashboard"})
    public String dashboard(Model model) {
        CurrentUser user = currentUserProvider.get();
        model.addAttribute("displayName", user.displayName());
        return "dashboard/index";
    }
}
