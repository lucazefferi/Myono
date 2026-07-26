package app.koraei.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import app.koraei.controller.ImportController;
import app.koraei.security.CurrentUser;
import app.koraei.security.CurrentUserProvider;
import app.koraei.service.ChatHistoryService;
import app.koraei.service.DashboardService;
import app.koraei.service.ImportJobService;

/**
 * The landing page after sign-in (RF-09).
 *
 * <p>Everything shown here comes from one cached call, which is what keeps the page inside the
 * 300 ms budget even as an athlete's history grows (spec NFR-P1).
 */
@Controller
public class DashboardController {

    private final DashboardService dashboard;
    private final ChatHistoryService chatHistory;
    private final ImportJobService importJobs;
    private final CurrentUserProvider currentUserProvider;

    public DashboardController(
            DashboardService dashboard,
            ChatHistoryService chatHistory,
            ImportJobService importJobs,
            CurrentUserProvider currentUserProvider) {
        this.dashboard = dashboard;
        this.chatHistory = chatHistory;
        this.importJobs = importJobs;
        this.currentUserProvider = currentUserProvider;
    }

    /**
     * Renders the whole application.
     *
     * <p>Each embedded section is the same fragment its standalone route uses, so this method's
     * job is simply to supply what those fragments expect. The dashboard figures come from one
     * cached call; the chat thread and job list are cheap reads.
     */
    @GetMapping({"/", "/dashboard"})
    public String dashboard(Model model) {
        CurrentUser user = currentUserProvider.get();
        UUID conversation = chatHistory.mostRecentConversationId(user.id()).orElse(null);

        model.addAttribute("displayName", user.displayName());
        model.addAttribute("summary", dashboard.summaryFor(user.id()));

        // Coach section.
        model.addAttribute("conversationId", conversation);
        model.addAttribute("messages",
                conversation == null ? List.of() : chatHistory.messagesOf(conversation, user.id()));

        // Import section.
        model.addAttribute("jobs", importJobs.recentFor(user.id()));
        model.addAttribute("maxFiles", ImportController.MAX_FILES_PER_REQUEST);

        return "dashboard/index";
    }
}
