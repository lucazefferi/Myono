package app.myono.service;

import app.myono.config.ImportExecutorConfig;
import app.myono.dto.GymBrief;
import app.myono.dto.GymDraft;
import app.myono.dto.PlanReview;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

/**
 * The gym cards of a new plan, written by Myono while the athlete looks at the proposal (16/12, Luca: «Le schede che devono
 * essere subito alla proposta»): a job on the server like the builder's ({@link ProposalJobs}), so the proposal shows them
 * before the yes, and the yes saves them instead of writing them again. Since 28/12 the coach then reads the whole plan
 * ({@link PlanReviewer}), and a plan with no card to write is a job for that alone.
 */
@Component
public class PlanCardDrafts extends ProposalJobs<PlanCardDrafts.Ask, PlanReviewer.Prepared> {

    /**
     * What the proposal was asked for: how many cards, beside which of the athlete's cards, the builder's answers, and the plan
     * they go in. A proposal asked again with something else does not take what was made for the old one.
     *
     * @param plan the request, without what the coach changed in it: that is the answer, not the question
     */
    public record Ask(int count, List<UUID> alongside, GymBrief asked, PlanBookService.Request plan) {
        /** The list received, copied (DECISIONI 2026-11-13 (17)). */
        public Ask {
            alongside = alongside == null ? List.of() : List.copyOf(alongside);
            plan = plan == null ? null : plan.withReview(PlanReview.NONE);
        }

        /** Whether the other proposal asked for the same gym cards: they are not written, and paid, twice. */
        public boolean sameCards(Ask other) {
            return count == other.count && alongside.equals(other.alongside) && java.util.Objects.equals(asked, other.asked);
        }

        /** What the cards are designed from: the answers of the form, or only how many. */
        public GymBrief brief() {
            return asked == null ? GymBrief.forAPlan(count) : asked.forThePlan(count);
        }
    }

    public PlanCardDrafts(@Qualifier(ImportExecutorConfig.GYM_PROPOSAL_EXECUTOR_BEAN) Executor executor) {
        super(executor, key -> new PlanReviewer.Prepared(GymDraft.problem(key), PlanReview.NONE), "plan cards");
    }

    /** Starts the athlete's proposal, or leaves the one already being made; {@code readAfter} when the coach reads the plan. */
    public Job<Ask, PlanReviewer.Prepared> start(UUID userId, Ask ask, boolean readAfter,
            Supplier<PlanReviewer.Prepared> work) {
        return start(userId, ask, work, () -> GymProgress.forAPlan(ask.count() > 0, readAfter));
    }
}
