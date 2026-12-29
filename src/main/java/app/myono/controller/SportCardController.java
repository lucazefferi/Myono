package app.myono.controller;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.myono.dto.SportCardBrief;
import app.myono.dto.SportCardDraft;
import app.myono.security.CurrentUserProvider;
import app.myono.service.ProposalJobs;
import app.myono.service.SportCardDesigner;
import app.myono.service.SportCardProposals;

/**
 * «Me la scrive Myono» for a card of a sport written by hand (12/12, «Altro»): the model writes it
 * ({@link SportCardDesigner}), and the creation page reopens on its «Scheda» step with the blocks written, to check
 * before «Crea». Nothing is saved here. A name the model reads as one of our sports goes to that sport's creation.
 *
 * <p>Like {@link RunCardController}: with htmx a job on the server ({@link SportCardProposals}) and a poller, without a
 * script the request waits for the card.
 */
@Controller
public class SportCardController {

    private final SportCardDesigner designer;
    private final SportCardProposals proposals;
    private final CurrentUserProvider currentUser;

    public SportCardController(SportCardDesigner designer, SportCardProposals proposals,
            CurrentUserProvider currentUser) {
        this.designer = designer;
        this.proposals = proposals;
        this.currentUser = currentUser;
    }

    /** The creation page of a sport written by hand, on that name. */
    static String pageOf(String sportName) {
        return "/plans/new?sport=OTHER&nome=" + URLEncoder.encode(sportName, StandardCharsets.UTF_8);
    }

    /** Starts the card. A brief that is not one on offer goes back to the page with the sentence, and calls no model. */
    @PostMapping("/plans/new/other")
    public String write(@RequestParam(required = false) String sportName,
            @RequestParam(name = "sportMinutes", required = false) String minutes, @RequestParam(required = false) String focus,
            @RequestParam(required = false) String level, @RequestParam(required = false) String wishes,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            RedirectAttributes redirect, HttpServletRequest request, HttpServletResponse response) {
        UUID userId = currentUser.get().id();
        SportCardBrief.Read read = SportCardBrief.read(sportName, minutes, focus, level, wishes);
        if (read.brief() == null) {
            String name = SportCardBrief.nameOf(sportName);
            if (name == null) {
                return HtmxRedirect.answer("redirect:/plans/new?sport=OTHER", redirect, request, response);
            }
            return refused(name, read.errorKey(), null, redirect, request, response);
        }
        SportCardBrief brief = read.brief();
        if (htmx != null) {
            model.addAttribute("sportWait", true);
            model.addAttribute("sportCardName", brief.sportName());
            var job = proposals.start(userId, brief, () -> designer.design(userId, brief));
            model.addAttribute("draftProgress", job.progress());
            return "fragments/sport-card-write :: pending";
        }
        return shown(brief, designer.design(userId, brief), redirect, request, response);
    }

    /** The proposal started by {@link #write}: still running, the poller again; done, the page with the card. */
    @GetMapping("/plans/new/other/ready")
    public String ready(@RequestParam(required = false) String nome, Model model, RedirectAttributes redirect,
            HttpServletRequest request, HttpServletResponse response) {
        UUID userId = currentUser.get().id();
        Optional<ProposalJobs.Job<SportCardBrief, SportCardDraft>> job = proposals.take(userId);
        if (job.isPresent() && !job.get().done()) {
            model.addAttribute("sportWait", true);
            model.addAttribute("sportCardName", job.get().brief().sportName());
            model.addAttribute("draftProgress", job.get().progress());
            return "fragments/sport-card-write :: polled";
        }
        if (job.isEmpty()) {
            String name = SportCardBrief.nameOf(nome);
            return name == null
                    ? HtmxRedirect.answer("redirect:/plans/new?sport=OTHER", redirect, request, response)
                    : refused(name, "plan.write.error.lost", null, redirect, request, response);
        }
        return shown(job.get().brief(), job.get().draft(), redirect, request, response);
    }

    private static String shown(SportCardBrief brief, SportCardDraft draft, RedirectAttributes redirect,
            HttpServletRequest request, HttpServletResponse response) {
        if (draft.ours() != null) {
            return HtmxRedirect.answer("redirect:/plans/new?sport=" + draft.ours().id(), redirect, request, response);
        }
        if (draft.failed()) {
            keepTheBrief(brief, redirect);
            return refused(brief.sportName(), draft.errorKey(), brief.wishes(), redirect, request, response);
        }
        keepTheBrief(brief, redirect);
        redirect.addFlashAttribute("blocksTyped", draft.toForm());
        redirect.addFlashAttribute("sportCardWritten", true);
        redirect.addFlashAttribute("sportCardWhy", draft.why());
        redirect.addFlashAttribute("sportWishes", brief.wishes());
        // At an address of its own, as in RunCardController: «Indietro» goes back to the last question.
        return HtmxRedirect.answer("redirect:" + pageOf(brief.sportName()) + "&scritta=1#blocchi", redirect, request, response);
    }

    private static void keepTheBrief(SportCardBrief brief, RedirectAttributes redirect) {
        redirect.addFlashAttribute("sportMinutesChosen", brief.minutes());
        redirect.addFlashAttribute("sportFocusChosen", brief.focus());
        redirect.addFlashAttribute("sportLevelChosen", brief.level());
    }

    private static String refused(String sportName, String errorKey, String wishes, RedirectAttributes redirect,
            HttpServletRequest request, HttpServletResponse response) {
        redirect.addFlashAttribute("sportCardError", errorKey);
        redirect.addFlashAttribute("sportWishes", wishes);
        return HtmxRedirect.answer("redirect:" + pageOf(sportName) + "&strada=scrivi#scrivi", redirect, request,
                response);
    }
}
