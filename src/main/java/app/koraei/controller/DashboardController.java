package app.koraei.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import app.koraei.security.CurrentUser;
import app.koraei.security.CurrentUserProvider;
import app.koraei.service.DashboardService;

/**
 * The landing page after sign-in (RF-09).
 *
 * <p>Everything shown here comes from one cached call, which is what keeps the page inside the
 * 300 ms budget even as an athlete's history grows (spec NFR-P1).
 */
@Controller
public class DashboardController {

    private final DashboardService dashboard;
    private final CurrentUserProvider currentUserProvider;

    public DashboardController(DashboardService dashboard, CurrentUserProvider currentUserProvider) {
        this.dashboard = dashboard;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping({"/", "/dashboard"})
    public String dashboard(Model model) {
        CurrentUser user = currentUserProvider.get();
        model.addAttribute("displayName", user.displayName());
        model.addAttribute("summary", dashboard.summaryFor(user.id()));
        return "dashboard/index";
    }
}
