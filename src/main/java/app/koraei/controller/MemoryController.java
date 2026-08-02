package app.koraei.controller;

import java.util.UUID;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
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
        model.addAttribute("memories", memory.listOldestFirst(user.id()));
        return "ai/memory";
    }

    /**
     * Writes a note by hand.
     *
     * <p>The coach records what it notices; the athlete knows things it never will — a knee that
     * complains on stairs, a shift pattern, a race in June. Until now the only way to get one of
     * those in here was to mention it in conversation and hope the coach chose to keep it.
     *
     * <p>Answers the same two ways as every other action on this list: the list alone for HTMX, a
     * redirect for a plain form post. A refusal comes back as a message above the list rather than
     * as an error page — being at the note ceiling is not an exception, it is an answer.
     */
    @PostMapping("/memory")
    public String add(@RequestParam(required = false) String content,
            @RequestHeader(value = "HX-Request", required = false) String htmxRequest,
            Model model, RedirectAttributes redirectAttributes) {

        CurrentUser user = currentUserProvider.get();
        String errorKey = memory.addNote(user.id(), content);
        return answer(user, errorKey, "memory.added", htmxRequest, model, redirectAttributes);
    }

    /**
     * Corrects one, including one the coach wrote.
     *
     * <p>That is deliberate. An athlete reading "tends to fade after 60 minutes" and knowing it was
     * one bad week should be able to fix it; a record you can only delete is one people delete
     * instead of correcting, and then the coach knows less than it did.
     *
     * <p>An id that is not theirs changes nothing and reports nothing — the list simply comes back
     * as it was. There is nothing to learn by guessing.
     */
    @PostMapping("/memory/{id}")
    public String edit(@PathVariable UUID id, @RequestParam(required = false) String content,
            @RequestHeader(value = "HX-Request", required = false) String htmxRequest,
            Model model, RedirectAttributes redirectAttributes) {

        CurrentUser user = currentUserProvider.get();
        String errorKey = memory.editNote(user.id(), id, content);
        return answer(user, errorKey, "memory.saved", htmxRequest, model, redirectAttributes);
    }

    /** The list in place for HTMX, a redirect for everyone else. */
    private String answer(CurrentUser user, String errorKey, String successKey,
            String htmxRequest, Model model, RedirectAttributes redirectAttributes) {

        if (htmxRequest != null) {
            model.addAttribute("memories", memory.listOldestFirst(user.id()));
            model.addAttribute("memoryError", errorKey);
            return "fragments/memory-list :: memoryList";
        }
        if (errorKey != null) {
            redirectAttributes.addFlashAttribute("memoryError", errorKey);
        } else {
            redirectAttributes.addFlashAttribute("successKey", successKey);
        }
        return "redirect:/memory";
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
            model.addAttribute("memories", memory.listOldestFirst(user.id()));
            return "fragments/memory-list :: memoryList";
        }

        if (forgotten) {
            redirectAttributes.addFlashAttribute("successKey", "memory.deleted");
        }
        return "redirect:/memory";
    }
}
