package app.hybrx.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.hybrx.dto.PhotoReading;
import app.hybrx.dto.TextLimits;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.MemoryService;
import app.hybrx.service.PhotoReadingService;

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
    private final PhotoUploadLimit photoLimit;
    private final PhotoIntake intake;
    private final CurrentUserProvider currentUserProvider;
    private final PhotoReadingService photos;

    public MemoryController(MemoryService memory, CurrentUserProvider currentUserProvider,
            PhotoReadingService photos,
            PhotoUploadLimit photoLimit,
            PhotoIntake intake) {
        this.photoLimit = photoLimit;
        this.intake = intake;
        this.memory = memory;
        this.currentUserProvider = currentUserProvider;
        this.photos = photos;
    }

    @GetMapping("/memory")
    public String memoryPage(Model model) {
        putListOnModel(model, currentUserProvider.get(), null);
        return "ai/memory";
    }

    /**
     * Everything the notes list draws, in one place.
     *
     * <p>One place because the list is rendered from five routes and one of the values is easy to
     * forget. It was: {@code canReadPhotos} was set on the page load alone, so the photograph control
     * appeared on arrival and then vanished the first time anything swapped the list — including the
     * swap that came back from reading a photograph. Found by using it, which is the only way a value
     * that is merely absent ever gets found.
     *
     * <p><b>It writes no sentence over one already there.</b> A refusal without the script arrives in
     * the flash, which Spring puts in the model before the page handler runs, and this wrote
     * {@code memoryError=null} over it: «Ricorda questo» refused showed no sentence and an empty box
     * (taglio 7, D7, 26/09 - the shape of the food card's refusal in the taglio 6).
     */
    private void putListOnModel(Model model, CurrentUser user, String errorKey) {
        putListOnModel(model, user, errorKey, null);
    }

    private void putListOnModel(
            Model model,
            CurrentUser user,
            String errorKey,
            String successKey) {
        model.addAttribute("memories", memory.listOldestFirst(user.id()));
        if (errorKey != null || !model.containsAttribute("memoryError")) {
            model.addAttribute("memoryError", errorKey);
        }
        if (successKey != null || !model.containsAttribute("memorySuccess")) {
            model.addAttribute("memorySuccess", successKey);
        }
        // Whether to draw the photograph control at all. There is nothing to press when no provider
        // is configured, and a button that can only fail is worse than no button.
        model.addAttribute("canReadPhotos", photos.isAvailable());
    }

    /**
     * Reads a photograph or a screenshot, and proposes a note from it.
     *
     * <p><b>Proposes.</b> The reading comes back with the athlete's own note box filled in, and
     * nothing is stored until they press the button that was already there. That is deliberate: a
     * note is read back into every future prompt, it is capped at 500 characters, and it is about
     * their body — a line written from a photograph by a machine and saved without being seen is the
     * one kind of memory nobody would want. They can edit it, or ignore it.
     *
     * <p>The image is not stored anywhere, at any point. It exists for the length of this request.
     *
     * <p>The text already in the note box travels as the caption, which is why there is no second
     * field: "this is my shoulder scan" written above the upload is exactly the context the coach
     * needs, and asking for it twice would be asking the same question twice. «Leggi la foto» is a
     * button of the note's own form ({@code formaction}): in a form of its own it sent the caption
     * only through htmx's {@code hx-include}, and without the script the words were lost (taglio 7,
     * critica della pagina E11). A refusal gives them back, as {@link #refused} does for a note.
     */
    @PostMapping("/memory/photo")
    public String readPhoto(@RequestParam(name = "photo", required = false) List<MultipartFile> uploads,
            @RequestParam(required = false) String content,
            @RequestHeader(value = "HX-Request", required = false) String htmxRequest,
            Model model, RedirectAttributes redirectAttributes) {

        CurrentUser user = currentUserProvider.get();
        // Prima di leggere il file, non dopo. Il tetto AI conta le chiamate al modello e arriva
        // quando la foto e' gia' tutta nell'heap; questo bounda proprio quei megabyte.
        if (photoLimit.blocks(user.id(), uploads)) {
            return refused(user, "photo.error.tooMany", content, null, htmxRequest, model, redirectAttributes);
        }
        PhotoIntake.Taken taken = imagesIn(uploads);
        if (taken.refused()) {
            return refused(user, taken.errorKey(), content, null, htmxRequest, model, redirectAttributes);
        }
        PhotoReading reading = photos.read(user.id(), content, taken.images());
        if (reading.messageKey() != null) {
            return refused(user, reading.messageKey(), content, null, htmxRequest, model, redirectAttributes);
        }

        if (htmxRequest == null) {
            // Without HTMX there is nowhere to put a proposal that is not stored yet, so the reading
            // is carried across the redirect and the note box comes back pre-filled from it.
            redirectAttributes.addFlashAttribute("photoReading", reading);
            return "redirect:/memory";
        }
        putListOnModel(model, user, null);
        model.addAttribute("photoReading", reading.isRead() ? reading : null);
        return "fragments/memory-list :: memoryList";
    }

    /**
     * The uploads, checked before they are read: see {@link PhotoIntake}.
     */
    private PhotoIntake.Taken imagesIn(List<MultipartFile> uploads) {
        return intake.from(uploads);
    }

    /**
     * Writes a note by hand.
     *
     * <p>The coach records what it notices; the athlete knows things it never will — a knee that
     * complains on stairs, a shift pattern, a race in June. Until now the only way to get one of
     * those in here was to mention it in conversation and hope the coach chose to keep it.
     *
     * <p>Answers the same two ways as every other action on this list: the list alone for HTMX, a
     * redirect for a plain form post. A refusal comes back as a sentence beside the form, with the
     * words still in the box, rather than as an error page — being at the note ceiling is not an
     * exception, it is an answer (see {@link #refused}).
     */
    @PostMapping("/memory")
    public String add(@RequestParam(required = false) String content,
            @RequestHeader(value = "HX-Request", required = false) String htmxRequest,
            Model model, RedirectAttributes redirectAttributes) {

        CurrentUser user = currentUserProvider.get();
        String errorKey = memory.addNote(user.id(), content);
        return answer(user, errorKey, "memory.added", content, null, htmxRequest, model, redirectAttributes);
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
        return answer(user, errorKey, "memory.saved", content, id, htmxRequest, model, redirectAttributes);
    }

    /** The list in place for HTMX, a redirect for everyone else; a refusal as {@link #refused}. */
    private String answer(CurrentUser user, String errorKey, String successKey, String typed, UUID editing,
            String htmxRequest, Model model, RedirectAttributes redirectAttributes) {
        if (errorKey != null) {
            return refused(user, errorKey, typed, editing, htmxRequest, model, redirectAttributes);
        }
        if (htmxRequest != null) {
            putListOnModel(model, user, null, successKey);
            return "fragments/memory-list :: memoryList";
        }
        redirectAttributes.addFlashAttribute("successKey", successKey);
        return "redirect:/memory";
    }

    /**
     * A refusal comes back with what was written, next to the form that sent it (taglio 7, D7 e D8).
     *
     * <p>The words go back into the box they came from - {@code memoryDraft}, and {@code memoryEditId}
     * for a correction, whose fold opens again with them - and the sentence sits beside that form,
     * where the athlete is looking, not above a list of thirty notes. Without the script in the flash,
     * to the sentence ({@code #memory-errore}); with it, the list fragment, never a {@code redirect:}:
     * htmx follows one and puts the whole page inside {@code #memory-list}, which the two photograph
     * refusals did until 26/09.
     */
    private String refused(CurrentUser user, String errorKey, String typed, UUID editing, String htmxRequest,
            Model model, RedirectAttributes redirectAttributes) {
        String draft = draftOf(typed);
        if (htmxRequest != null) {
            putListOnModel(model, user, errorKey);
            model.addAttribute("memoryDraft", draft);
            model.addAttribute("memoryEditId", editing);
            return "fragments/memory-list :: memoryList";
        }
        redirectAttributes.addFlashAttribute("memoryError", errorKey);
        if (draft != null) {
            redirectAttributes.addFlashAttribute("memoryDraft", draft);
        }
        if (editing != null) {
            redirectAttributes.addFlashAttribute("memoryEditId", editing);
        }
        return "redirect:/memory#memory-errore";
    }

    /**
     * What was typed, for the way back: at most one character past the field, so a refusal for being
     * too long is still one, and a megabyte sent by hand does not travel in the session (S-201).
     */
    private static String draftOf(String typed) {
        if (typed == null || typed.isBlank()) {
            return null;
        }
        return typed.length() > TextLimits.MEMORY_NOTE + 1 ? typed.substring(0, TextLimits.MEMORY_NOTE + 1) : typed;
    }

    /**
     * Puts a closed note back among the live ones.
     *
     * <p>Written as the other half of letting the coach close a note (V52): a close is right nearly
     * always and wrong sometimes - it misheard, or the calves came back a fortnight later - and
     * without this the only way out of a wrong close is to delete the note and write it again, which
     * loses the date it started. But no version of the application ever closed one: the only writer
     * of {@code resolved_at} was {@code closeAthleteNote}, which no {@code @Tool} ever offered to the
     * model (scan, giro 3). So today this finds nothing to reopen. Whether the chat should close
     * notes - and this stays - or not - and this goes, with the two columns - is S-100, still open.
     *
     * <p>Same two answers as deleting, for the same reason: the list alone for HTMX, a redirect for
     * a plain form post.
     */
    @PostMapping("/memory/{id}/reopen")
    public String reopen(
            @PathVariable UUID id,
            @RequestHeader(value = "HX-Request", required = false) String htmxRequest,
            Model model,
            RedirectAttributes redirectAttributes) {

        CurrentUser user = currentUserProvider.get();
        boolean reopened = memory.reopen(id, user.id());

        if (htmxRequest != null) {
            putListOnModel(
                    model,
                    user,
                    null,
                    reopened ? "memory.reopened" : null);
            return "fragments/memory-list :: memoryList";
        }
        if (reopened) {
            redirectAttributes.addFlashAttribute("successKey", "memory.reopened");
        }
        return "redirect:/memory";
    }

    /**
     * Deletes one memory, scoped by both id and authenticated athlete.
     *
     * <p>A missing id and someone else's id behave identically: the list comes back unchanged.
     * HTMX receives the same complete fragment model as add/edit, so photo controls and feedback
     * do not disappear after the swap.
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
            putListOnModel(
                    model,
                    user,
                    null,
                    forgotten ? "memory.deleted" : null);
            return "fragments/memory-list :: memoryList";
        }

        if (forgotten) {
            redirectAttributes.addFlashAttribute("successKey", "memory.deleted");
        }
        return "redirect:/memory";
    }
}
