package app.myono.controller;

import app.myono.controller.PendingPlans.Pending;
import app.myono.dto.AthleteEventView;
import app.myono.dto.PlanAnswers;
import app.myono.dto.PlanChange;
import app.myono.dto.PlanNoteSaid;
import app.myono.dto.PlanWishes;
import app.myono.dto.RaceBrief;
import app.myono.dto.TextLimits;
import app.myono.exception.NotFoundException;
import app.myono.model.BesideChoice;
import app.myono.model.EventKind;
import app.myono.model.PlanReason;
import app.myono.model.SportType;
import app.myono.security.CurrentUserProvider;
import app.myono.service.GymBuilder;
import app.myono.service.GymProgress;
import app.myono.service.PlanBookService;
import app.myono.service.PlanCardDrafts;
import app.myono.service.PlanFromAnswers;
import app.myono.service.PlanNoteReader;
import app.myono.service.PlanProposals;
import app.myono.service.PlanReviewer;
import app.myono.service.ProposalJobs;
import app.myono.service.Welcome;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * «Il tuo piano» (28/12, every week of it since 01/01): the plan of the questions, shown before it is written (06/11, Davide: «"visiona proposta
 * del piano" [...] "conferma e metti a calendario"»), corrected with the athlete's own words, and put on the calendar by the
 * yes. Nothing is saved before.
 */
@Controller
public class PlanProposalController {

    static final String PROPOSAL = "/piani/proposta";

    private final PlanBookService book;
    private final PlanProposals proposals;
    private final PlanPage planPage;
    private final PendingPlans pendings;
    private final PlanWords words;
    private final GymBuilder gymBuilder;
    private final Welcome welcome;
    private final CurrentUserProvider currentUser;
    private final CurrentAthlete athlete;
    private final app.myono.service.MuscleWork muscles;

    public PlanProposalController(PlanBookService book, PlanProposals proposals, PlanPage planPage, PendingPlans pendings, PlanWords words,
            GymBuilder gymBuilder, Welcome welcome, CurrentUserProvider currentUser, CurrentAthlete athlete,
            app.myono.service.MuscleWork muscles) {
        this.book = book;
        this.proposals = proposals;
        this.planPage = planPage;
        this.pendings = pendings;
        this.words = words;
        this.gymBuilder = gymBuilder;
        this.welcome = welcome;
        this.currentUser = currentUser;
        this.athlete = athlete;
        this.muscles = muscles;
    }

    /**
     * The week as the yes would write it: counted again at every opening, for free, with nothing on the calendar. While Myono
     * writes the gym cards (16/12) and the coach reads the plan (28/12) it is the waiting page. A finished job is taken
     * before the plan is counted, because its week says the cards and the days (23/12); a job starts only after it, once the
     * plan can be created.
     */
    @GetMapping("/piani/proposta")
    public String proposal(HttpSession session, Locale locale, Model model, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        Pending plan = pendings.of(session, userId).orElse(null);
        if (plan == null) {
            return "redirect:" + NewPlanController.WHY;
        }
        model.addAttribute("barHidden", true);
        model.addAttribute("footerHidden", true);
        var job = plan.ready() ? Optional.<ProposalJobs.Job<PlanCardDrafts.Ask, PlanReviewer.Prepared>>empty()
                : pendings.job(plan, false);
        if (job.isPresent() && job.get().done()) {
            plan = plan.with(job.get());
            pendings.put(session, plan);
        }
        PlanProposals.Proposal proposal = proposals.propose(userId, plan.request(), plan.drafted(), locale);
        if (!proposal.created()) {
            pendings.drop(session);
            return refused(proposal.outcome(), plan, redirect);
        }
        if (!plan.ready()) {
            job = pendings.job(plan, true);
        }
        if (job.isPresent() && !job.get().done()) {
            GymProgress.Shown progress = job.get().progress();
            int cards = job.get().brief().count();
            model.addAttribute("planWait", true);
            model.addAttribute("draftProgress", progress);
            model.addAttribute("planCardNow", cardNow(progress, cards));
            model.addAttribute("readyFrom", 1);
            model.addAttribute("readyTo", cardsReady(progress, cards, false));
            // The sessions of the other sports are written at once: their notebooks are there from the start, and the gym ones
            // count after them (18/12, Luca: «E per schede di altre discipline ovviamente»).
            List<String> others = proposal.week().sessions().stream().filter(one -> one.sport() != SportType.STRENGTH)
                    .map(one -> one.icon()).toList();
            model.addAttribute("otherReady", others);
            model.addAttribute("readyOffset", others.size());
            return "training/plan-proposal-wait";
        }
        if (job.isPresent() && !plan.ready()) {
            // Written at once, with nothing to wait for: the proposal again, with the cards in its week.
            plan = plan.with(job.get());
            pendings.put(session, plan);
            proposal = proposals.propose(userId, plan.request(), plan.drafted(), locale);
        }
        PlanAnswers answers = plan.answers();
        PendingPlans.Trains trains = pendings.trains(answers, athlete.now().today());
        // Two races joined into the plan already open: that plan has its days and its sessions, and nothing said here is of it.
        boolean joined = plan.request().choice() == PlanBookService.Choice.MERGE;
        PlanNoteReader.Read taken = joined ? new PlanNoteReader.Read(PlanWishes.NONE, PlanChange.NONE, false, null)
                : PlanFromAnswers.withoutTheGym(PlanFromAnswers.takenBy(answers, trains.trained(), trains.goal()), plan.request());
        PlanChange written = PlanFromAnswers.asWritten(taken.change(), proposal.week());
        List<SportType> leftOut = PlanFromAnswers.leftOut(trains.trained(), plan.request());
        model.addAttribute("proposal", proposal);
        PlanPage.View page = PlanPage.towards(planPage.of(proposal, joined ? null : answers.shape().main(),
                joined || taken.change().km() != null ? null : plan.request().baselineKm(), locale),
                joined ? app.myono.service.RaceOutlook.NONE : pendings.outlookOf(answers, athlete.now().today()));
        model.addAttribute("planPage", page);
        model.addAttribute("cardMuscles", muscles.ofProposed(userId, page.cards().stream().map(GymCarousel.Item::card).toList()));
        model.addAttribute("planFor", PlanPage.reasonKey(answers.reason()));
        model.addAttribute("planRace", raceOf(proposal, answers));
        // What became of the words on the race: the hard runs the coach chose for it, or its note in the calendar (29/12).
        RaceBrief race = plan.request().race();
        List<PlanWishes.HardRun> turn = joined || race.sport() == null || !plan.request().wishes().runs().isEmpty() ? List.of()
                : plan.request().review().runs();
        model.addAttribute("raceRuns", turn.stream().map(run -> "run.write.kind." + run.name()).toList());
        model.addAttribute("raceNote", !joined && turn.isEmpty() && race.details() != null);
        model.addAttribute("gymCardsToWrite", proposal.week().hasGymWithoutCard() ? pendings.toWrite(plan) : 0);
        model.addAttribute("gymMethod", plan.drafted() == null || plan.drafted().failed() ? null : plan.drafted().method());
        model.addAttribute("understood", PlanNoteSaid.of(taken.wishes(), written, proposal.week(), proposal.hardRuns(), locale));
        model.addAttribute("changeLeft", plan.left());
        model.addAttribute("canChange", !joined);
        model.addAttribute("sessionsAWeek", plan.request().daysPerWeek());
        model.addAttribute("leftOut", leftOut.stream().map(sport -> "sport." + sport.name().toLowerCase(Locale.ROOT)).toList());
        model.addAttribute("fewerThanAsked", leftOut.isEmpty() && proposal.dropped() == 0
                && taken.change().asksMoreThan(written));
        // The guide keeps days of rest, two for who is starting: said when the plan uses fewer days than it was given, and not
        // when what empties a day is another workout, which the page says by itself.
        model.addAttribute("daysUsed", joined || proposal.dropped() > 0 ? 0
                : proposal.week().days().stream().filter(day -> !day.sessions().isEmpty()).count());
        model.addAttribute("daysGiven", PlanFromAnswers.daysOf(answers, taken.wishes()).size());
        return shell("training/plan-proposal", answers, model);
    }

    /** The race the plan ends on: the date of the calendar it was made for, or the one it marks. */
    private static AthleteEventView raceOf(PlanProposals.Proposal proposal, PlanAnswers answers) {
        return answers.reason() != PlanReason.RACE || proposal.plan() == null ? null
                : proposal.plan().events().stream()
                        .filter(one -> answers.eventId() == null ? one.kind() == EventKind.RACE : answers.eventId().equals(one.id()))
                        .max(Comparator.comparing(AthleteEventView::eventOn)).orElse(null);
    }

    /** The page of the questions, with nothing to count: «Indietro» is the last one, answered. */
    private static String shell(String view, PlanAnswers answers, Model model) {
        model.addAttribute("backTo", NewPlanController.lastOf(answers));
        model.addAttribute("backExact", true);
        return view;
    }

    /**
     * The poller of the waiting page (16/12): itself again with the bar while the cards are written, and a reload of the
     * proposal when they are there - or when there is nothing to wait for any more.
     *
     * @param last   the last words of the wait have been shown: now the proposal
     * @param before how many notebooks the page has already (18/12)
     * @param others how many of the page's notebooks are of the other sports
     */
    @GetMapping("/piani/proposta/schede")
    public String cards(@RequestParam(name = "fine", required = false) String last,
            @RequestParam(name = "pronte", required = false) Integer before,
            @RequestParam(name = "altre", required = false) Integer others,
            HttpSession session, Model model, HttpServletResponse response) {
        UUID userId = currentUser.get().id();
        var job = last != null ? Optional.<ProposalJobs.Job<PlanCardDrafts.Ask, PlanReviewer.Prepared>>empty()
                : pendings.of(session, userId).filter(plan -> !plan.ready()).flatMap(plan -> pendings.peek(userId));
        if (job.isEmpty()) {
            response.setHeader("HX-Refresh", "true");
            response.setStatus(HttpServletResponse.SC_NO_CONTENT);
            return null;
        }
        GymProgress.Shown progress = job.get().progress();
        int cards = job.get().brief().count();
        model.addAttribute("planWait", true);
        model.addAttribute("draftProgress", progress);
        model.addAttribute("readyFrom", (before == null ? 0 : Math.max(0, before)) + 1);
        model.addAttribute("readyOffset", others == null ? 0 : Math.max(0, others));
        model.addAttribute("readyTo", cardsReady(progress, cards, job.get().done()));
        if (job.get().done()) {
            // The cards are there: the last words, «Scrivo il piano di allenamento», while the week is drawn (Luca, 16/12).
            model.addAttribute("planFinal", true);
        } else {
            model.addAttribute("planCardNow", cardNow(progress, cards));
        }
        return "training/plan-proposal-wait :: polled";
    }

    /**
     * «Cambia qualcosa: scrivilo o dillo». The words are read once into closed lists ({@link PlanNoteReader}), join what was
     * asked before, and the week is made again. A change that is not understood, or that no plan can take, leaves the week as
     * it is and gives the words back.
     */
    @PostMapping("/piani/proposta/cambia")
    public String change(@RequestParam(required = false) String parole, HttpSession session, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        Pending plan = pendings.of(session, userId).orElse(null);
        if (plan == null) {
            return "redirect:" + NewPlanController.WHY;
        }
        String words = TextLimits.clip(parole, TextLimits.PLAN_NOTE);
        if (words == null || words.isBlank()) {
            return "redirect:" + PROPOSAL;
        }
        // Nothing these words can change, and nothing to pay for reading them: a plan joined to the one already open, or a race
        // that has left the calendar meanwhile.
        if (plan.request().choice() == PlanBookService.Choice.MERGE) {
            return notChanged("plan.change.notHere", words, redirect);
        }
        LocalDate today = athlete.now().today();
        if (plan.answers().eventId() != null && pendings.dateOf(plan.answers(), today).isEmpty()) {
            return notChanged("trainingPlan.error.event", words, redirect);
        }
        PlanWords.Heard heard = this.words.hear(plan.answers(), plan.request(), words, plan.request());
        if (heard.errorKey() != null) {
            return notChanged(heard.errorKey(), words, redirect);
        }
        PlanAnswers answers = heard.answers();
        PlanNoteReader.Read read = heard.read();
        PlanBookService.Request request = heard.request();
        PlanProposals.Tried tried = proposals.tried(userId, request);
        request = tried.request();
        PlanBookService.Outcome outcome = tried.outcome();
        if (!outcome.created()) {
            redirect.addFlashAttribute("changeErrorArg", NewPlanController.argumentOf(outcome.error(), request));
            return notChanged(outcome.asks() ? "trainingPlan.error.notOpened" : outcome.error(), words, redirect);
        }
        if (outcome.empty()) {
            return notChanged("plan.race.error.tooClose", words, redirect);
        }
        session.setAttribute(NewPlanController.ANSWERS, answers);
        pendings.change(session, plan, new Pending(answers, request, read.left()), read.change().gym() ? words : null);
        return "redirect:" + PROPOSAL;
    }

    private static String notChanged(String why, String words, RedirectAttributes redirect) {
        redirect.addFlashAttribute("changeError", why);
        redirect.addFlashAttribute("changeWords", words);
        return "redirect:" + PROPOSAL + "#cambia";
    }

    /**
     * «Mettile lo stesso», «Saltale» and «Non metterle» (30/11, Luca: «più che un vietare metterei un alert»): the same request
     * with the sessions on the days that already have other workouts, or not. Anything but a {@link BesideChoice} is a 404.
     */
    @PostMapping("/piani/proposta/accanto")
    public String beside(@RequestParam("si") String yes, HttpSession session, RedirectAttributes redirect) {
        BesideChoice choice = BesideChoice.of(yes).orElseThrow(() -> new NotFoundException("scelta"));
        UUID userId = currentUser.get().id();
        Pending plan = pendings.of(session, userId).orElse(null);
        if (plan == null) {
            return "redirect:" + NewPlanController.WHY;
        }
        PlanBookService.Request remade = plan.request().beside(choice);
        PlanBookService.Outcome outcome = proposals.outcomeOf(userId, remade);
        if (!outcome.created()) {
            pendings.drop(session);
            return refused(outcome, plan, redirect);
        }
        pendings.put(session, plan.withRequest(remade));
        return "redirect:" + PROPOSAL;
    }

    /**
     * «Va bene, si parte»: the plan written for real, with the cards of the proposal on the days they were seen ({@link
     * PlanProposals#writeCards}), and the Home, where today's session is. Without cards - they could not be written while the
     * athlete waited - Myono writes them now, beside the athlete's own.
     */
    @PostMapping("/piani/conferma")
    public String confirm(HttpSession session, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        Pending plan = pendings.of(session, userId).orElse(null);
        if (plan == null) {
            return "redirect:" + NewPlanController.WHY;
        }
        pendings.drop(session);
        PlanBookService.Outcome outcome = book.create(userId, plan.request());
        if (!outcome.created()) {
            return refused(outcome, plan, redirect);
        }
        welcome.done(userId);
        int missing = pendings.toWrite(plan);
        if (!plan.shown().isEmpty()) {
            proposals.writeCards(userId, outcome.planId(), plan.request(), plan.drafted());
        } else if (missing > 0) {
            book.attachMyonoCards(userId, outcome.planId(), gymBuilder.writeForAPlan(userId, missing, plan.cards(),
                    PlanBookService.gymAskedOf(plan.request())), PlanBookService.daysOfMyonosCards(plan.request()));
        }
        session.removeAttribute(NewPlanController.ANSWERS);
        redirect.addFlashAttribute("successKey", "plan.started");
        return "redirect:/dashboard";
    }

    /** A plan that can no longer be created: the question about the other race plan, or the page of what was refused. */
    private static String refused(PlanBookService.Outcome outcome, Pending plan, RedirectAttributes redirect) {
        if (outcome.asks()) {
            redirect.addFlashAttribute("conflict", outcome.conflict());
            return "redirect:" + NewPlanController.lastOf(plan.answers());
        }
        return NewPlanController.refused(outcome.error() == null ? "trainingPlan.error.gone" : outcome.error(), plan.answers(),
                plan.request(), redirect);
    }

    /**
     * How many of the cards are ready, for the notebooks of the waiting page (18/12, Luca: «quando una scheda è pronta fai
     * apparire un mini taccuino»): the parts written count towards the cards, a card in two halves is ready with both, and a
     * finished job has them all.
     */
    static int cardsReady(GymProgress.Shown shown, int cards, boolean done) {
        if (done) {
            return cards;
        }
        return shown.parts() <= 0 ? 0 : Math.min(cards, shown.partsDone() * cards / shown.parts());
    }

    /**
     * Which card the waiting page says is being written, «Scrivo la scheda 2» (Luca, 16/12): the cards are written in parts that
     * run together, and a single card can be written in two halves, so the parts done count towards the cards.
     */
    static int cardNow(GymProgress.Shown shown, int cards) {
        return cards <= 1 || shown.parts() <= 0 ? 1 : Math.min(cards, shown.partsDone() * cards / shown.parts() + 1);
    }
}
