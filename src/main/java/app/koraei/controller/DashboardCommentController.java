package app.koraei.controller;

import java.util.UUID;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import app.koraei.dto.BoxAdvice;
import app.koraei.dto.BoxExchange;
import app.koraei.dto.GymCoachReply;
import app.koraei.model.DashboardBox;
import app.koraei.security.CurrentUserProvider;
import app.koraei.service.DashboardCommentService;

/**
 * The coach's advice under one dashboard section, and the questions asked about it.
 *
 * <p>Both are POSTs. The comment is fetched by the page itself once it has painted — the athlete
 * asked for advice waiting under every box, and the way to have that without a five-completion
 * page render is to write it once a day and read it thereafter. The service enforces the once, so
 * a page reloaded ten times costs one call; this controller only routes.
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

    /** Today's advice for one section, generated if it does not exist yet. */
    @PostMapping("/dashboard/comment/{box}")
    public String comment(@PathVariable String box, Model model) {
        DashboardBox section = DashboardBox.fromId(box).orElse(null);
        if (section == null) {
            // A name nobody wrote. Send them back to the page rather than explain.
            return "redirect:/dashboard";
        }

        UUID userId = currentUser.get().id();
        GymCoachReply reply = comments.generate(userId, section);
        // Re-read rather than trusting the reply: the row carries the time it was written, which
        // the page prints under the advice, and a stored answer returned unchanged has an older
        // one than now.
        return render(model, section, storedAdvice(userId, section),
                comments.latestExchange(userId, section),
                reply.isAnswered() ? null : reply.messageKey());
    }

    /** One question typed under a section, answered and kept for the rest of the day. */
    @PostMapping("/dashboard/ask/{box}")
    public String ask(@PathVariable String box,
            @RequestParam(name = "question", required = false) String question, Model model) {
        DashboardBox section = DashboardBox.fromId(box).orElse(null);
        if (section == null) {
            return "redirect:/dashboard";
        }

        UUID userId = currentUser.get().id();
        GymCoachReply reply = comments.ask(userId, section, question);
        // The whole block comes back: today's advice, the answer that was just written, and an
        // empty input for the next question. The answer is re-read from the store rather than
        // taken from the reply, so there is one description of what the box is showing and the
        // page after a reload cannot disagree with the page after a swap.
        return render(model, section, storedAdvice(userId, section),
                comments.latestExchange(userId, section),
                reply.isAnswered() ? null : reply.messageKey());
    }

    /** The advice already on file, so answering a question does not erase it. */
    private BoxAdvice storedAdvice(UUID userId, DashboardBox section) {
        return comments.stored(userId).get(section);
    }

    private String render(Model model, DashboardBox section, BoxAdvice advice,
            BoxExchange exchange, String errorKey) {
        model.addAttribute("box", section);
        model.addAttribute("boxAdvice", advice);
        model.addAttribute("boxExchange", exchange);
        model.addAttribute("boxCommentError", errorKey);
        // Already resolved, so the fragment must not ask for it again on load — that is what would
        // turn one call into a loop.
        model.addAttribute("boxCommentPending", false);
        return "fragments/box-comment :: comment";
    }
}
