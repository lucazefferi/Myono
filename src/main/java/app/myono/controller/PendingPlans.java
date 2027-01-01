package app.myono.controller;

import app.myono.dto.AthleteEventView;
import app.myono.dto.AthleteNow;
import app.myono.dto.GymCard;
import app.myono.dto.GymDraft;
import app.myono.dto.PlanAnswers;
import app.myono.dto.PlanReview;
import app.myono.model.BesideChoice;
import app.myono.model.RaceGoal;
import app.myono.service.AthleteEventService;
import app.myono.service.GymBuilder;
import app.myono.service.PlanBookService;
import app.myono.service.PlanCardDrafts;
import app.myono.service.PlanFromAnswers;
import app.myono.service.RaceOutlook;
import app.myono.service.PlanReviewer;
import app.myono.service.ProgrammeService;
import app.myono.service.ProposalJobs;
import app.myono.service.RecentRuns;
import app.myono.service.UserService;
import jakarta.servlet.http.HttpSession;
import java.io.Serializable;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.stereotype.Component;

/**
 * The plan that waits for «Va bene, si parte» (06/11, Davide: «visiona proposta del piano»): in the athlete's session, one at a
 * time, and the job that prepares it - Myono's gym cards (16/12) and the coach that reads the whole plan (28/12). The two
 * questions of «Nuovo piano» put it here, and the page of the proposal takes it from here.
 */
@Component
class PendingPlans {

    static final String PENDING = "myono.planProposal";

    private final PlanCardDrafts drafts;
    private final PlanReviewer reviewer;
    private final GymBuilder gymBuilder;
    private final ProgrammeService programme;
    private final UserService users;
    private final AthleteEventService events;
    private final RecentRuns runs;

    PendingPlans(PlanCardDrafts drafts, PlanReviewer reviewer, GymBuilder gymBuilder, ProgrammeService programme,
            UserService users, AthleteEventService events, RecentRuns runs) {
        this.drafts = drafts;
        this.reviewer = reviewer;
        this.gymBuilder = gymBuilder;
        this.programme = programme;
        this.users = users;
        this.events = events;
        this.runs = runs;
    }

    /**
     * What the yes writes.
     *
     * @param answers the answers it was made from, for «Indietro» and for «Cambia qualcosa»
     * @param drafted Myono's gym cards, or null when the plan needs none or they are not written yet
     * @param ready   nothing more to wait for: the cards are written and the coach has read the plan
     * @param left    a part of the last «Cambia qualcosa» was not understood: said once the waiting page is over, where a flash
     *                would not arrive
     */
    record Pending(PlanAnswers answers, PlanBookService.Request request, GymDraft drafted, boolean ready, boolean left)
            implements Serializable {

        private static final long serialVersionUID = 1L;

        Pending(PlanAnswers answers, PlanBookService.Request request, boolean left) {
            this(answers, request, null, false, left);
        }

        /** The proposal as the job left it. */
        Pending with(ProposalJobs.Job<PlanCardDrafts.Ask, PlanReviewer.Prepared> job) {
            return new Pending(answers, request.withReview(job.draft().review()),
                    job.brief().count() > 0 ? job.draft().cards() : null, true, left);
        }

        /** The same proposal with another request, already read: its cards and its corrections stay. */
        Pending withRequest(PlanBookService.Request other) {
            return new Pending(answers, other, drafted, ready, left);
        }

        /** The athlete's own gym cards in the plan. */
        List<UUID> cards() {
            return request.gym().days().theirs();
        }

        /** Myono's gym cards as the athlete sees them; none while they are not written. */
        List<GymCard> shown() {
            return drafted == null || drafted.failed() ? List.of() : drafted.cards();
        }
    }

    /** The date of the calendar these answers are for, when it is still there and still to come. */
    Optional<AthleteEventView> dateOf(PlanAnswers answers, LocalDate today) {
        return events.view(answers.userId(), answers.eventId(), today).filter(found -> !found.isPast());
    }

    /**
     * The request of these answers, with what the profile and the calendar say today.
     *
     * @param before the request it takes the place of, for the choices given on the way (a second race plan, the days with other
     *               workouts), or null
     */
    PlanBookService.Request requestOf(PlanAnswers answers, AthleteNow now, PlanBookService.Choice choice,
            PlanBookService.Request before) {
        UUID userId = answers.userId();
        AthleteEventView date = dateOf(answers, now.today()).orElse(null);
        PlanBookService.Request asked = PlanFromAnswers.requestOf(answers, users.getDisciplines(userId), date,
                users.trainingPlaceOf(userId), PlanFromAnswers.goalOf(answers, date) == null ? null : runs.weeklyKm(userId, now),
                now.today(), before == null ? choice : before.choice());
        return before == null || !before.besideOthers() ? asked
                : asked.beside(BesideChoice.of(true, before.hardBesideOk()));
    }

    /**
     * What a proposal trains and which race block it has: what its words can change ({@link PlanFromAnswers#takenBy}).
     *
     * @param goal the race with a block of its own, or null
     */
    record Trains(PlanFromAnswers.Trained trained, RaceGoal goal) {
    }

    Trains trains(PlanAnswers answers, LocalDate today) {
        AthleteEventView date = dateOf(answers, today).orElse(null);
        return new Trains(PlanFromAnswers.trainedFor(answers, users.getDisciplines(answers.userId()), date),
                PlanFromAnswers.goalOf(answers, date));
    }

    /** Whether the race of these answers can be had by its day, from the kilometres they said; nothing for a plan without one. */
    RaceOutlook outlookOf(PlanAnswers answers, LocalDate today) {
        if (answers.reason() != app.myono.model.PlanReason.RACE) {
            return RaceOutlook.NONE;
        }
        LocalDate on = answers.eventId() == null ? PlanFromAnswers.raceDayOf(answers, today)
                : dateOf(answers, today).map(AthleteEventView::eventOn).orElse(null);
        Integer km = answers.shape().km();
        return RaceOutlook.of(answers.race(), users.getDisciplines(answers.userId()), km == null ? null : java.math.BigDecimal.valueOf(km), today, on);
    }

    /** The pending plan of this athlete: one left in the session by another account is nobody's. */
    Optional<Pending> of(HttpSession session, UUID userId) {
        return session.getAttribute(PENDING) instanceof Pending found && userId.equals(found.answers().userId())
                ? Optional.of(found) : Optional.empty();
    }

    void put(HttpSession session, Pending pending) {
        session.setAttribute(PENDING, pending);
    }

    void drop(HttpSession session) {
        session.removeAttribute(PENDING);
    }

    /** A new proposal: in the session, with its job started while the page of the wait is on its way. */
    void propose(HttpSession session, Pending pending) {
        Pending before = of(session, pending.answers().userId()).orElse(null);
        put(session, pending);
        job(pending, true, before, null);
    }

    /**
     * A proposal the athlete corrected with their words (18/12, Luca: «io volevo solo rifare le schede»). When they are about the
     * gym and the cards are as many as before, those are corrected, not designed again from nothing.
     */
    void change(HttpSession session, Pending before, Pending after, String gymWords) {
        put(session, after);
        List<GymCard> shown = before.shown();
        boolean corrected = gymWords != null && !shown.isEmpty() && shown.size() == toWrite(after);
        job(after, true, before, !corrected ? null
                : ask -> gymBuilder.revise(after.answers().userId(), ask.brief(), shown, gymWords));
    }

    /** How many gym cards of this plan Myono writes; none with the generator off. */
    int toWrite(Pending pending) {
        return programme.isAvailable() ? PlanBookService.myonoCardsOf(pending.request(), pending.cards()) : 0;
    }

    /** The job of this athlete as it stands, finished or not, left where it is. */
    Optional<ProposalJobs.Job<PlanCardDrafts.Ask, PlanReviewer.Prepared>> peek(UUID userId) {
        return drafts.peek(userId);
    }

    /**
     * The job of this proposal: the one already there, or a new one when {@code start}; empty when there is no card to write
     * and nobody to read the plan.
     */
    Optional<ProposalJobs.Job<PlanCardDrafts.Ask, PlanReviewer.Prepared>> job(Pending pending, boolean start) {
        return job(pending, start, null, null);
    }

    /**
     * @param before the proposal this one takes the place of, or null
     * @param writer who writes the cards of a new job, or null for the builder from the answers
     */
    private Optional<ProposalJobs.Job<PlanCardDrafts.Ask, PlanReviewer.Prepared>> job(Pending pending, boolean start,
            Pending before, Function<PlanCardDrafts.Ask, GymDraft> writer) {
        UUID userId = pending.answers().userId();
        PlanCardDrafts.Ask ask = askOf(pending);
        boolean read = reviewer.reads(pending.request());
        if (ask.count() <= 0 && !read) {
            return Optional.empty();
        }
        var last = drafts.peek(userId);
        if (last.isPresent() && !last.get().done()) {
            return last;
        }
        if (last.isPresent() && ask.equals(last.get().brief())) {
            return drafts.take(userId);
        }
        if (!start) {
            return Optional.empty();
        }
        GymDraft written = alreadyWritten(ask, before, last.orElse(null));
        return Optional.of(drafts.start(userId, ask, read, () -> read(userId, ask,
                ask.count() <= 0 ? null : written != null ? written : writer != null ? writer.apply(ask)
                        : gymBuilder.draftForAPlan(userId, ask.count(), ask.alongside(), ask.asked()))));
    }

    private PlanCardDrafts.Ask askOf(Pending pending) {
        return new PlanCardDrafts.Ask(toWrite(pending), pending.cards(), PlanBookService.gymAskedOf(pending.request()),
                pending.request());
    }

    /**
     * The plan changed and its gym cards did not: the ones the athlete has seen, or the ones finished while they were changing it,
     * are read in the new plan, not written and paid again. Null when there are none.
     */
    private GymDraft alreadyWritten(PlanCardDrafts.Ask ask, Pending before,
            ProposalJobs.Job<PlanCardDrafts.Ask, PlanReviewer.Prepared> last) {
        GymDraft found = before != null && before.drafted() != null && ask.sameCards(askOf(before)) ? before.drafted()
                : last != null && ask.sameCards(last.brief()) ? last.draft().cards() : null;
        return found == null || found.failed() ? null : found;
    }

    /** The cards just written, or null for a plan with none, and the whole plan read by the coach (28/12). */
    private PlanReviewer.Prepared read(UUID userId, PlanCardDrafts.Ask ask, GymDraft written) {
        return reviewer.reads(ask.plan()) ? reviewer.review(userId, ask.plan(), written, ask.brief())
                : new PlanReviewer.Prepared(written, PlanReview.NONE);
    }
}
