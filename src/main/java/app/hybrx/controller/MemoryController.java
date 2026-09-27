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

import app.hybrx.dto.MemoryEntry;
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
 *
 * <p><b>Since the taglio 7 (mock 24, 26/09)</b> writing and correcting a note happen in two sheets,
 * «Aggiungi una nota» ({@code ?aggiungi=true}) and «Modifica la nota» ({@code ?nota=<id>}), and the
 * three posts that write - a note, a correction, the reading of a photograph - answer with a redirect,
 * with or without the script: the page comes back with the sheet open and the words in it on a refusal,
 * or with the sentence on success. The sheets are the pact of {@code /programmazione} and
 * {@code /plans/{id}}: the same with and without the script, nothing swapped out from under a box being
 * written in. The X stays an htmx post that swaps the list.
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

    /**
     * The page, with one of the two sheets open when it was asked for.
     *
     * @param aggiungi {@code ?aggiungi=true}: «Aggiungi una nota» arrives open (the `+` without the
     *     script, a refused note, a photograph read)
     * @param nota {@code ?nota=<id>}: «Modifica la nota» arrives open with that note. Found in the list
     *     this page already reads, which is the athlete's own: an id that is not theirs - or not an id at
     *     all - opens nothing and says nothing, and costs no query (critica del server al piano, E8).
     *     Read as text, so a malformed value is not a 400 page
     */
    @GetMapping("/memory")
    public String memoryPage(@RequestParam(required = false) String aggiungi,
            @RequestParam(required = false) String nota, Model model) {
        putListOnModel(model, currentUserProvider.get(), null);
        @SuppressWarnings("unchecked")
        List<MemoryEntry> notes = (List<MemoryEntry>) model.getAttribute("memories");
        MemoryEntry editing = notes == null || nota == null ? null : notes.stream()
                .filter(entry -> entry.id().toString().equals(nota))
                .findFirst().orElse(null);
        model.addAttribute("editing", editing);
        model.addAttribute("openSheet", editing != null ? EDIT_SHEET
                : "true".equals(aggiungi) ? ADD_SHEET : null);
        return "ai/memory";
    }

    /** The ids of the two sheets, which are also their anchors. */
    private static final String ADD_SHEET = "nota-nuova";
    private static final String EDIT_SHEET = "nota-modifica";

    /**
     * Everything the notes list draws, in one place.
     *
     * <p>One place because the list is rendered from three routes - the page, the X and «È tornato» -
     * and one of the values is easy to forget. It was, when there were five: {@code canReadPhotos} was
     * set on the page load alone, so the photograph control appeared on arrival and then vanished the
     * first time anything swapped the list — including the swap that came back from reading a
     * photograph. Found by using it, which is the only way a value that is merely absent ever gets
     * found.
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
            RedirectAttributes redirectAttributes) {

        CurrentUser user = currentUserProvider.get();
        // Prima di leggere il file, non dopo. Il tetto AI conta le chiamate al modello e arriva
        // quando la foto e' gia' tutta nell'heap; questo bounda proprio quei megabyte.
        if (photoLimit.blocks(user.id(), uploads)) {
            return refused("photo.error.tooMany", content, null, redirectAttributes);
        }
        PhotoIntake.Taken taken = imagesIn(uploads);
        if (taken.refused()) {
            return refused(taken.errorKey(), content, null, redirectAttributes);
        }
        PhotoReading reading = photos.read(user.id(), content, taken.images());
        if (reading.messageKey() != null) {
            return refused(reading.messageKey(), content, null, redirectAttributes);
        }
        // Back to the sheet it came from, with the proposal in the box and what the coach saw under
        // it: after the reading the athlete presses the button that was already there (critica della
        // pagina al piano, E11 - it went back to the page with the sheet closed).
        redirectAttributes.addFlashAttribute("photoReading", reading);
        return "redirect:/memory?aggiungi=true#" + ADD_SHEET;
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
     * <p>From the sheet «Aggiungi una nota», with a redirect: to the new note on success, back to the
     * open sheet with the words in the box on a refusal, rather than an error page — being at the note
     * ceiling is not an exception, it is an answer (see {@link #refused}).
     */
    @PostMapping("/memory")
    public String add(@RequestParam(required = false) String content, RedirectAttributes redirectAttributes) {

        CurrentUser user = currentUserProvider.get();
        String errorKey = memory.addNote(user.id(), content);
        if (errorKey != null) {
            return refused(errorKey, content, null, redirectAttributes);
        }
        // The list reads oldest first, as it always has (T7-D15): the new note is the last one, and the
        // page lands on it rather than at the top of a long list.
        redirectAttributes.addFlashAttribute("successKey", "memory.added");
        return "redirect:/memory#nota-ultima";
    }

    /**
     * Corrects one, including one the coach wrote.
     *
     * <p>That is deliberate. An athlete reading "tends to fade after 60 minutes" and knowing it was
     * one bad week should be able to fix it; a record you can only delete is one people delete
     * instead of correcting, and then the coach knows less than it did.
     *
     * <p>From the sheet «Modifica la nota», with a redirect to the note. An id that is not theirs
     * changes nothing and says nothing about it: the page comes back as after any correction, and
     * there is nothing to learn by guessing.
     */
    @PostMapping("/memory/{id}")
    public String edit(@PathVariable UUID id, @RequestParam(required = false) String content,
            RedirectAttributes redirectAttributes) {

        CurrentUser user = currentUserProvider.get();
        String errorKey = memory.editNote(user.id(), id, content);
        if (errorKey != null) {
            return refused(errorKey, content, id, redirectAttributes);
        }
        redirectAttributes.addFlashAttribute("successKey", "memory.saved");
        return "redirect:/memory#nota-" + id;
    }

    /**
     * A refusal comes back with what was written, in the sheet that sent it (taglio 7, D7 e D8).
     *
     * <p>The sheet opens again ({@code ?aggiungi=true}, or {@code ?nota=<id>} for a correction) with the
     * words in its box - {@code memoryDraft} - and the sentence inside it, at its anchor. Until 26/09
     * the box came back empty and the sentence stood above the list; and the photograph's two refusals
     * answered htmx with a {@code redirect:}, which put the whole page inside the list.
     */
    private String refused(String errorKey, String typed, UUID editing, RedirectAttributes redirectAttributes) {
        redirectAttributes.addFlashAttribute("memoryError", errorKey);
        String draft = draftOf(typed);
        if (draft != null) {
            redirectAttributes.addFlashAttribute("memoryDraft", draft);
        }
        return editing == null
                ? "redirect:/memory?aggiungi=true#" + ADD_SHEET
                : "redirect:/memory?nota=" + editing + "#" + EDIT_SHEET;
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
