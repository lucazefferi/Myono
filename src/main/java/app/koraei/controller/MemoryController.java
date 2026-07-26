package app.koraei.controller;

import java.util.UUID;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.koraei.security.CurrentUser;
import app.koraei.security.CurrentUserProvider;
import app.koraei.service.MemoryService;

/**
 * Lets an athlete see and delete what the coach remembers about them (RF-11).
 *
 * <p>This page is a transparency obligation as much as a feature. The system stores inferences
 * about a person's health and habits, and GDPR gives them the right to see and correct that. It is
 * also simply good practice: an athlete who can read "tends to fade after 60 minutes" understands
 * why the coach says what it says.
 */
@Controller
public class MemoryController {

    private final MemoryService memory;
    private final CurrentUserProvider currentUserProvider;

    public MemoryController(MemoryService memory, CurrentUserProvider currentUserProvider) {
        this.memory = memory;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping("/memory")
    public String memoryPage(Model model) {
        CurrentUser user = currentUserProvider.get();
        model.addAttribute("memories", memory.listAll(user.id()));
        return "ai/memory";
    }

    /**
     * Deletes one memory.
     *
     * <p>A missing id and someone else's id behave identically: the list comes back unchanged.
     * There is nothing to learn by guessing.
     *
     * <p>Two ways of answering, for one reason: memories are shown on the dashboard as well as on
     * their own page. Redirecting to {@code /memory} threw the athlete off the dashboard they were
     * reading, in order to show them a page they had not asked for. When the request comes from
     * HTMX the list alone comes back and the swap happens where they are standing; without
     * JavaScript the redirect is still the only sane answer to a form post.
     *
     * @param htmxRequest set by HTMX on requests it makes; absent for a plain form post
     */
    @PostMapping("/memory/{id}/delete")
    public String forget(
            @PathVariable UUID id,
            @RequestHeader(value = "HX-Request", required = false) String htmxRequest,
            Model model,
            RedirectAttributes redirectAttributes) {

        CurrentUser user = currentUserProvider.get();
        boolean forgotten = memory.forget(id, user.id());

        if (htmxRequest != null) {
            model.addAttribute("memories", memory.listAll(user.id()));
            return "fragments/memory-list :: memoryList";
        }

        if (forgotten) {
            redirectAttributes.addFlashAttribute("successKey", "memory.deleted");
        }
        return "redirect:/memory";
    }
}
