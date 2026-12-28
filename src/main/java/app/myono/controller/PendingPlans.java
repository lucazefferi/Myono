package app.myono.controller;

import app.myono.dto.GymBrief;
import app.myono.dto.GymDraft;
import app.myono.dto.PlanAnswers;
import app.myono.dto.PlanReview;
import app.myono.service.GymBuilder;
import app.myono.service.PlanBookService;
import app.myono.service.PlanCardDrafts;
import app.myono.service.PlanReviewer;
import app.myono.service.ProgrammeService;
import app.myono.service.ProposalJobs;
import jakarta.servlet.http.HttpSession;
import java.io.Serializable;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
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

    PendingPlans(PlanCardDrafts drafts, PlanReviewer reviewer, GymBuilder gymBuilder, ProgrammeService programme) {
        this.drafts = drafts;
        this.reviewer = reviewer;
        this.gymBuilder = gymBuilder;
        this.programme = programme;
    }

    /**
     * What the yes writes.
     *
     * @param answers the answers it was made from, for «Indietro» and for «Cambia qualcosa»
     * @param drafted Myono's gym cards, or null when the plan needs none or they are not written yet
     * @param ready   nothing more to wait for: the cards are written and the coach has read the plan
     */
    record Pending(PlanAnswers answers, PlanBookService.Request request, GymDraft drafted, boolean ready)
            implements Serializable {

        private static final long serialVersionUID = 1L;

        Pending(PlanAnswers answers, PlanBookService.Request request) {
            this(answers, request, null, false);
        }

        /** The proposal as the job left it. */
        Pending with(ProposalJobs.Job<PlanCardDrafts.Ask, PlanReviewer.Prepared> job) {
            return new Pending(answers, request.withReview(job.draft().review()),
                    job.brief().count() > 0 ? job.draft().cards() : null, true);
        }

        /** The same proposal with another request, already read: its cards and its corrections stay. */
        Pending withRequest(PlanBookService.Request other) {
            return new Pending(answers, other, drafted, ready);
        }

        /** The athlete's own gym cards in the plan. */
        List<UUID> cards() {
            return request.gym().cards();
        }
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
        put(session, pending);
        job(pending, true);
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
        UUID userId = pending.answers().userId();
        PlanBookService.Request request = pending.request();
        int missing = toWrite(pending);
        if (missing <= 0 && !reviewer.reads(request)) {
            return Optional.empty();
        }
        var ask = new PlanCardDrafts.Ask(missing, pending.cards(), PlanBookService.gymAskedOf(request), request);
        var job = drafts.take(userId);
        if (job.isPresent() && (!job.get().done() || ask.equals(job.get().brief()))) {
            return job;
        }
        if (!start) {
            return Optional.empty();
        }
        // The plan changed and its gym cards did not: the ones just written are read in the new plan, not written again.
        GymDraft written = job.filter(one -> ask.sameCards(one.brief())).map(one -> one.draft().cards())
                .filter(one -> !one.failed()).orElse(null);
        return Optional.of(drafts.start(userId, ask, reviewer.reads(request), () -> read(userId, ask,
                ask.count() <= 0 ? null : written != null ? written : write(userId, ask))));
    }

    private GymDraft write(UUID userId, PlanCardDrafts.Ask ask) {
        GymBrief asked = ask.asked();
        return gymBuilder.draftForAPlan(userId, ask.count(), ask.alongside(), asked);
    }

    /** The cards just written, or null for a plan with none, and the whole plan read by the coach (28/12). */
    private PlanReviewer.Prepared read(UUID userId, PlanCardDrafts.Ask ask, GymDraft written) {
        return reviewer.reads(ask.plan()) ? reviewer.review(userId, ask.plan(), written, ask.brief())
                : new PlanReviewer.Prepared(written, PlanReview.NONE);
    }
}
