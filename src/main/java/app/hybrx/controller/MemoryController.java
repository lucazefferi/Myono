package app.hybrx.controller;

import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.hybrx.dto.MemoryEntry;
import app.hybrx.dto.Pages;
import app.hybrx.dto.TextLimits;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.HistoryAndRecordsService;
import app.hybrx.service.MemoryService;

/**
 * Lets an athlete see, write, correct and delete what the coach remembers about them (RF-11).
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
 * or with the sentence on success. The sheets are the pact of {@code /planned} and
 * {@code /plans/{id}}: the same with and without the script, nothing swapped out from under a box being
 * written in. The X stays an htmx post that swaps the list. A page opened before that release still posts
 * the three with htmx, and is answered with {@code HX-Redirect} ({@link #answer}).
 */
@Controller
public class MemoryController {

    private final MemoryService memory;
    private final CurrentUserProvider currentUserProvider;

    public MemoryController(MemoryService memory, CurrentUserProvider currentUserProvider) {
        this.memory = memory;
        this.currentUserProvider = currentUserProvider;
    }

    /**
     * The page, with the edit sheet open when it was asked for.
     *
     * <p>No «Aggiungi una nota» since 03/10 (Luca: *«le abitudini derivate da AI non devono poter essere
     * aggiunte dallo user, ma può solo toglierle»*): nothing on this page writes a note by hand. What the
     * athlete says reaches the coach by being read - the chat, the check-up, the setup - and what the
     * coach learned is counted from their record every night. Here they read, correct, set aside, close
     * and delete.
     *
     * @param nota {@code ?nota=<id>}: «Modifica la nota» arrives open with that note - a note, not a habit,
     *     which is set aside and never reworded (03/10). Found in the list
     *     this page already reads, which is the athlete's own: an id that is not theirs - or not an id at
     *     all - opens nothing and says nothing, and costs no query (critica del server al piano, E8).
     *     Read as text, so a malformed value is not a 400 page
     */
    @GetMapping("/memory")
    public String memoryPage(@RequestParam(required = false) String nota,
            @RequestParam(required = false) String p, Model model) {
        putListOnModel(model, currentUserProvider.get(), null, p);
        @SuppressWarnings("unchecked")
        List<MemoryEntry> notes = (List<MemoryEntry>) model.getAttribute("memories");
        MemoryEntry editing = notes == null || nota == null ? null : notes.stream()
                .filter(entry -> !entry.isHabit() && entry.id().toString().equals(nota))
                .findFirst().orElse(null);
        model.addAttribute("editing", editing);
        model.addAttribute("openSheet", editing != null ? EDIT_SHEET : null);
        return "ai/memory";
    }

    /** The id of the edit sheet, which is also its anchor. */
    private static final String EDIT_SHEET = "nota-modifica";

    /**
     * What the notes list draws - the notes, and the sentence of a swap - in one place, because the list
     * is rendered from three routes: the page, the X and «È tornato».
     *
     * <p><b>It writes no refusal into the model.</b> A refusal arrives in the flash, which Spring puts in
     * the model before the page handler runs, and the sheets of the page read it from there; until 26/09
     * this wrote {@code memoryError=null} over it, and «Ricorda questo» refused showed no sentence and an
     * empty box (taglio 7, D7). Since the redesign no route hands the list a refusal at all, and the
     * parameter that carried one is gone (verifica del server, D7, 27/09).
     */
    private void putListOnModel(Model model, CurrentUser user, String successKey, String asked) {
        List<MemoryEntry> notes = memory.listAll(user.id());
        model.addAttribute("memories", notes);
        model.addAttribute("memorySuccess", successKey);
        putSummaryPage(model, notes, asked);
    }

    /**
     * «Riassunti chat» a pagine di dieci, le più recenti in alto (Luca, 11/10: <i>«in ordine cronologico, in alto le più
     * recenti in basso le più vecchie, paginazione a 10»</i>). Fino ad allora la pagina era dalla più vecchia, con il
     * campo per scrivere in fondo: il campo non c'è più dal 03/10, e si arrivava al 30/07 prima di vedere ieri.
     * Il numero lo scrive chi vuole: illeggibile è la prima pagina, oltre la fine è l'ultima ({@link Pages}).
     */
    static void putSummaryPage(Model model, List<MemoryEntry> notes, String asked) {
        List<MemoryEntry> summaries = notes.stream().filter(note -> !note.isHabit() && note.isOpen()).toList();
        int size = HistoryAndRecordsService.A_PAGE;
        int last = summaries.isEmpty() ? 0 : (summaries.size() - 1) / size;
        int page = Math.min(Pages.read(asked), last);
        model.addAttribute("summaries", summaries.subList(page * size, Math.min(summaries.size(), (page + 1) * size)));
        model.addAttribute("summaryCount", summaries.size());
        model.addAttribute("summaryPage", page);
        model.addAttribute("summaryLast", last);
    }

    /**
     * Corrects one note: the athlete's words, or what the server read in them.
     *
     * <p>A record you can only delete is one people delete instead of correcting, and then the coach
     * knows less than it did. Not a habit (03/10): a habit is counted from the record every night and
     * the athlete sets it aside with «Non è così»; its id is refused here like one that is not theirs.
     *
     * <p>From the sheet «Modifica la nota», with a redirect to the note. The same words saved again are
     * «Salvata» and cost nothing; an id that is not theirs - or a note gone meanwhile - changes nothing,
     * costs nothing and says nothing: the page comes back to the list (verifica del server, D2, 27/09 -
     * both used to pay an embedding and one of the twenty-five).
     */
    @PostMapping("/memory/{id}")
    public String edit(@PathVariable UUID id, @RequestParam(required = false) String content,
            @RequestParam(required = false) String p,
            RedirectAttributes redirectAttributes, HttpServletRequest request, HttpServletResponse response) {

        CurrentUser user = currentUserProvider.get();
        Reply reply = new Reply(redirectAttributes, request, response);
        String errorKey = memory.editNote(user.id(), id, content);
        if (MemoryService.NO_SUCH_NOTE.equals(errorKey)) {
            return answer("/memory", reply);
        }
        if (errorKey != null) {
            return refused(errorKey, content, id, p, reply);
        }
        redirectAttributes.addFlashAttribute("successKey", "memory.saved");
        return answer(onPage(p) + "#nota-" + id, reply);
    }

    /**
     * A refusal comes back with what was written, in the sheet that sent it (taglio 7, D7 e D8).
     *
     * <p>The sheet opens again ({@code ?aggiungi=true}, or {@code ?nota=<id>} for a correction) with the
     * words in its box - {@code memoryDraft} - and the sentence inside it, at its anchor. Until 26/09
     * the box came back empty and the sentence stood above the list; and the photograph's two refusals
     * answered htmx with a {@code redirect:}, which put the whole page inside the list.
     */
    private String refused(String errorKey, String typed, UUID editing, String p, Reply reply) {
        reply.redirectAttributes().addFlashAttribute("memoryError", errorKey);
        String draft = draftOf(typed);
        if (draft != null) {
            reply.redirectAttributes().addFlashAttribute("memoryDraft", draft);
        }
        // Only the edit sheet is left to come back to: nothing writes a note by hand since 03/10.
        int page = Pages.read(p);
        return answer("/memory?nota=" + editing + (page == 0 ? "" : "&p=" + page) + "#" + EDIT_SHEET, reply);
    }

    /** What a writing route needs to answer in the terms of whoever asked. */
    private record Reply(RedirectAttributes redirectAttributes, HttpServletRequest request,
            HttpServletResponse response) {
    }

    /**
     * The redirect, or {@code HX-Redirect} with a 204 to htmx - never a {@code redirect:} to htmx.
     *
     * <p>No template of the page posts these routes with htmx any more, but a {@code /memory} opened before
     * the release still does ({@code hx-post}, {@code hx-target="#memory-list"}): htmx follows a 302, and the
     * whole page landed inside the list - the symptom the (12) had closed, brought back by the redesign
     * (verifica delle prove, 6; the rule is in {@code src/main/resources/templates/CLAUDE.md}). To htmx
     * the same place, and the flash with it ({@link HtmxRedirect}, shared with the photo forms since 06/10).
     */
    private static String answer(String target, Reply reply) {
        return HtmxRedirect.answer("redirect:" + target, reply.redirectAttributes(), reply.request(),
                reply.response());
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
     * «Non è così»: the athlete sets a habit aside. The row stays and the night keeps it current, so a
     * habit the data no longer support disappears as any other; while set aside it reaches no prompt
     * and no rule of Java's ({@code MemoryService.hideHabit}). Same two answers as deleting.
     */
    @PostMapping("/memory/{id}/hide")
    public String hide(
            @PathVariable UUID id,
            @RequestHeader(value = "HX-Request", required = false) String htmxRequest,
            @RequestParam(required = false) String p,
            Model model,
            RedirectAttributes redirectAttributes) {

        CurrentUser user = currentUserProvider.get();
        boolean hidden = memory.hideHabit(id, user.id());
        return answer(htmxRequest, p, model, redirectAttributes, user, hidden ? "memory.hidden" : null);
    }

    /** The reverse of {@link #hide}: the coach reads the habit again. */
    @PostMapping("/memory/{id}/unhide")
    public String unhide(
            @PathVariable UUID id,
            @RequestHeader(value = "HX-Request", required = false) String htmxRequest,
            @RequestParam(required = false) String p,
            Model model,
            RedirectAttributes redirectAttributes) {

        CurrentUser user = currentUserProvider.get();
        boolean shown = memory.unhideHabit(id, user.id());
        return answer(htmxRequest, p, model, redirectAttributes, user, shown ? "memory.unhidden" : null);
    }

    /** The list alone for HTMX, a redirect for a plain form post: the pact of every X on this page. */
    private String answer(String htmxRequest, String p, Model model, RedirectAttributes redirectAttributes,
            CurrentUser user, String successKey) {
        if (htmxRequest != null) {
            putListOnModel(model, user, successKey, p);
            return "fragments/memory-list :: memoryList";
        }
        if (successKey != null) {
            redirectAttributes.addFlashAttribute("successKey", successKey);
        }
        return backTo(p);
    }

    /** Senza script, di nuovo sulla pagina dei riassunti da cui è partito il gesto (11/10). */
    private static String backTo(String p) {
        return Pages.read(p) == 0 ? "redirect:/memory" : "redirect:" + onPage(p) + "#riassunti";
    }

    /** La pagina dei riassunti da cui si è partiti, senza {@code ?p=0}. */
    private static String onPage(String p) {
        int page = Pages.read(p);
        return page == 0 ? "/memory" : "/memory?p=" + page;
    }

    /**
     * Puts a closed note back among the live ones.
     *
     * <p>Written as the other half of letting the coach close a note (V52): a close is right nearly
     * always and wrong sometimes - it misheard, or the calves came back a fortnight later - and
     * without this the only way out of a wrong close is to delete the note and write it again, which
     * loses the date it started. Since 03/10 the coach does close notes: {@code proposeNoteClosed}
     * proposes it, the athlete's yes writes {@code resolved_at} ({@code MemoryService.closeNote}),
     * and the note goes among the ones that no longer hold, which is where this button is. Until
     * 04/11 this javadoc said that no {@code @Tool} ever closed one and that this found nothing to
     * reopen - true at giro 3 of the scan, false for a month (DA-FARE §54).
     *
     * <p>Same two answers as deleting, for the same reason: the list alone for HTMX, a redirect for
     * a plain form post.
     */
    @PostMapping("/memory/{id}/reopen")
    public String reopen(
            @PathVariable UUID id,
            @RequestHeader(value = "HX-Request", required = false) String htmxRequest,
            @RequestParam(required = false) String p,
            Model model,
            RedirectAttributes redirectAttributes) {

        CurrentUser user = currentUserProvider.get();
        boolean reopened = memory.reopen(id, user.id());

        if (htmxRequest != null) {
            putListOnModel(model, user, reopened ? "memory.reopened" : null, p);
            return "fragments/memory-list :: memoryList";
        }
        if (reopened) {
            redirectAttributes.addFlashAttribute("successKey", "memory.reopened");
        }
        return backTo(p);
    }

    /**
     * Deletes one memory, scoped by both id and authenticated athlete.
     *
     * <p>A missing id and someone else's id behave identically: the list comes back unchanged. HTMX
     * receives the list alone, with its sentence; a plain post, a redirect to the page.
     */
    @PostMapping("/memory/{id}/delete")
    public String forget(
            @PathVariable UUID id,
            @RequestHeader(value = "HX-Request", required = false) String htmxRequest,
            @RequestParam(required = false) String p,
            Model model,
            RedirectAttributes redirectAttributes) {

        CurrentUser user = currentUserProvider.get();
        boolean forgotten = memory.forget(id, user.id());

        if (htmxRequest != null) {
            putListOnModel(model, user, forgotten ? "memory.deleted" : null, p);
            return "fragments/memory-list :: memoryList";
        }

        if (forgotten) {
            redirectAttributes.addFlashAttribute("successKey", "memory.deleted");
        }
        return backTo(p);
    }
}
