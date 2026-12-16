package app.myono.service;

import app.myono.config.ImportExecutorConfig;
import app.myono.dto.GymBrief;
import app.myono.dto.GymDraft;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

/**
 * The gym cards of a new plan, written by Myono while the athlete looks at the proposal (16/12, Luca: «Le schede che devono
 * essere subito alla proposta»): a job on the server like the builder's ({@link ProposalJobs}), so the proposal shows them
 * before the yes, and the yes saves them instead of writing them again.
 */
@Component
public class PlanCardDrafts extends ProposalJobs<PlanCardDrafts.Ask, GymDraft> {

    /**
     * What the cards were asked for: how many, beside which of the athlete's cards, and the builder's answers. A proposal
     * asked again with something else does not take cards written for the old one.
     */
    public record Ask(int count, List<UUID> alongside, GymBrief asked) {
        /** The list received, copied (DECISIONI 2026-11-13 (17)). */
        public Ask {
            alongside = alongside == null ? List.of() : List.copyOf(alongside);
        }
    }

    public PlanCardDrafts(@Qualifier(ImportExecutorConfig.GYM_PROPOSAL_EXECUTOR_BEAN) Executor executor) {
        super(executor, GymDraft::problem, "plan cards");
    }

    /** Starts the cards of the athlete's proposal, or leaves the ones already being written. */
    public Job<Ask, GymDraft> start(UUID userId, Ask ask, Supplier<GymDraft> design) {
        return start(userId, ask, design, GymProgress::forAJob);
    }
}
