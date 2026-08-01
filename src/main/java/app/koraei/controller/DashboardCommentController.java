package app.koraei.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;

import app.koraei.dto.GymCoachReply;
import app.koraei.model.DashboardBox;
import app.koraei.security.CurrentUserProvider;
import app.koraei.service.DashboardCommentService;

/**
 * "What do you make of this?", for one dashboard section.
 *
 * <p>A POST, and only ever from a button the athlete pressed. Nothing on this page generates a
 * comment because the page was rendered: four sections commented on every visit would be four
 * billed completions each time somebody opens the dashboard, which is the page they open most.
 *
 * <p>The section is named in the path and resolved against a closed set. An unrecognised name is
 * refused rather than defaulted — unlike a colour or a tone there is no harmless section to fall
 * back to, and defaulting would mean paying for a completion about something nobody asked about.
 */
@Controller
public class DashboardCommentController {

    private final DashboardCommentService comments;
    private final CurrentUserProvider currentUser;

    public DashboardCommentController(DashboardCommentService comments,
            CurrentUserProvider currentUser) {
        this.comments = comments;
        this.currentUser = currentUser;
    }

    @PostMapping("/dashboard/comment/{box}")
    public String comment(@PathVariable String box, Model model) {
        DashboardBox section = DashboardBox.fromId(box).orElse(null);
        if (section == null) {
            // A name nobody wrote. Send them back to the page rather than explain.
            return "redirect:/dashboard";
        }

        GymCoachReply reply = comments.generate(currentUser.get().id(), section);
        model.addAttribute("box", section);
        model.addAttribute("boxComment", reply.isAnswered() ? reply.safeHtml() : null);
        model.addAttribute("boxCommentError", reply.isAnswered() ? null : reply.messageKey());
        return "fragments/box-comment :: comment";
    }
}
