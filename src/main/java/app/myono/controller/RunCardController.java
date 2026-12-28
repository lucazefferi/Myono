package app.myono.controller;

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

import app.myono.dto.RunBrief;
import app.myono.dto.RunDraft;
import app.myono.model.SportType;
import app.myono.security.CurrentUserProvider;
import app.myono.service.ProposalJobs;
import app.myono.service.RunDesigner;
import app.myono.service.RunProposals;

/**
 * «Me la scrive Myono» for a run or trail card (12/12): the model writes it ({@link RunDesigner}), and the creation page
 * reopens on its «Scheda» step with the blocks written, to check before «Crea». Nothing is saved here.
 *
 * <p>With htmx the proposal is a job on the server ({@link RunProposals}): the request puts the waiting screen on the page and
 * returns, the screen polls {@link #ready}, and the finished card comes back through the flash. Without a script the request
 * waits for the card.
 */
@Controller
public class RunCardController {

    /**
     * Where a written card is shown: the creation page of the sport, at an address of its own ({@code scritta}). The page of
     * the questions keeps its address and its answers, so «Indietro» from the card goes back to the last question (28/12).
     */
    static String pageOf(SportType sport) {
        return "redirect:/plans/new?sport=" + sport.id() + "&scritta=1#blocchi";
    }

    private final RunDesigner designer;
    private final RunProposals proposals;
    private final CurrentUserProvider currentUser;

    public RunCardController(RunDesigner designer, RunProposals proposals, CurrentUserProvider currentUser) {
        this.designer = designer;
        this.proposals = proposals;
        this.currentUser = currentUser;
    }

    /**
     * Starts the card. A brief that is not one on offer goes back to the page with the sentence, and calls no model.
     *
     * @param sport {@code RUNNING} or {@code TRAIL}
     */
    @PostMapping("/plans/new/run")
    public String write(@RequestParam(required = false) String sport, @RequestParam(required = false) String kind,
            @RequestParam(required = false) String minutes, @RequestParam(required = false) String km,
            @RequestParam(required = false) String wishes,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            RedirectAttributes redirect, HttpServletRequest request, HttpServletResponse response) {
        UUID userId = currentUser.get().id();
        SportType chosen = RunBrief.SPORTS.stream().filter(one -> one.id().equals(sport)).findFirst()
                .orElse(SportType.RUNNING);
        RunBrief.Read read = RunBrief.read(chosen, kind, minutes, km, wishes);
        if (read.brief() == null) {
            return refused(chosen, read.errorKey(), wishes, redirect, request, response);
        }
        RunBrief brief = read.brief();
        if (htmx != null) {
            model.addAttribute("runSport", chosen.id());
            model.addAttribute("runWait", true);
            var job = proposals.start(userId, brief, () -> designer.design(userId, brief));
            model.addAttribute("draftProgress", job.progress());
            return "fragments/run-write :: pending";
        }
        return shown(brief, designer.design(userId, brief), redirect, request, response);
    }

    /**
     * The proposal started by {@link #write}: still running, the poller again with the bar out of band; done, the page with
     * the card. Without a proposal - taken by another page, or lost with a release - the page with the sentence.
     */
    @GetMapping("/plans/new/run/ready")
    public String ready(@RequestParam(required = false) String sport, Model model, RedirectAttributes redirect,
            HttpServletRequest request, HttpServletResponse response) {
        UUID userId = currentUser.get().id();
        Optional<ProposalJobs.Job<RunBrief, RunDraft>> job = proposals.take(userId);
        if (job.isPresent() && !job.get().done()) {
            model.addAttribute("runSport", job.get().brief().sport().id());
            model.addAttribute("runWait", true);
            model.addAttribute("draftProgress", job.get().progress());
            return "fragments/run-write :: polled";
        }
        SportType chosen = RunBrief.SPORTS.stream().filter(one -> one.id().equals(sport)).findFirst()
                .orElse(SportType.RUNNING);
        if (job.isEmpty()) {
            return refused(chosen, "plan.write.error.lost", null, redirect, request, response);
        }
        return shown(job.get().brief(), job.get().draft(), redirect, request, response);
    }

    /** The card in the page's «Scheda» step, or the sentence in the panel with what the athlete had written. */
    private static String shown(RunBrief brief, RunDraft draft, RedirectAttributes redirect, HttpServletRequest request,
            HttpServletResponse response) {
        if (draft.failed()) {
            redirect.addFlashAttribute("runKindSaid", brief.kind());
            redirect.addFlashAttribute("runMinutesSaid", brief.minutes());
            redirect.addFlashAttribute("runKmSaid", brief.km());
            return refused(brief.sport(), draft.errorKey(), brief.wishes(), redirect, request, response);
        }
        redirect.addFlashAttribute("blocksTyped", draft.toForm(brief.sport()));
        redirect.addFlashAttribute("runWritten", true);
        return HtmxRedirect.answer(pageOf(brief.sport()), redirect, request, response);
    }

    private static String refused(SportType sport, String errorKey, String wishes, RedirectAttributes redirect,
            HttpServletRequest request, HttpServletResponse response) {
        redirect.addFlashAttribute("runError", errorKey);
        redirect.addFlashAttribute("runWishes", wishes);
        return HtmxRedirect.answer("redirect:/plans/new?sport=" + sport.id() + "&strada=scrivi#scrivi", redirect, request,
                response);
    }
}
