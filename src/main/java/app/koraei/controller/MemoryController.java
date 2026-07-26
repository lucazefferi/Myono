package app.koraei.controller;

import java.util.UUID;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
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
     * <p>A missing id and someone else's id behave identically: the page reloads unchanged. There
     * is nothing to learn by guessing.
     */
    @PostMapping("/memory/{id}/delete")
    public String forget(@PathVariable UUID id, RedirectAttributes redirectAttributes) {
        CurrentUser user = currentUserProvider.get();
        if (memory.forget(id, user.id())) {
            redirectAttributes.addFlashAttribute("successKey", "memory.deleted");
        }
        return "redirect:/memory";
    }
}
