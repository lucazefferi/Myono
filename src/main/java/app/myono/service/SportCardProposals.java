package app.myono.service;

import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import app.myono.config.ImportExecutorConfig;
import app.myono.dto.SportCardBrief;
import app.myono.dto.SportCardDraft;

/**
 * The card of another sport as a job on the server, which the page polls (12/12): the same waiting screen and bar as the
 * run's ({@link RunProposals}), on the same executor.
 */
@Component
public class SportCardProposals extends ProposalJobs<SportCardBrief, SportCardDraft> {

    public SportCardProposals(@Qualifier(ImportExecutorConfig.GYM_PROPOSAL_EXECUTOR_BEAN) Executor executor) {
        super(executor, SportCardDraft::problem, "sport card");
    }

    /** Starts the athlete's card proposal, or leaves the one already running. */
    public Job<SportCardBrief, SportCardDraft> start(UUID userId, SportCardBrief brief, Supplier<SportCardDraft> design) {
        return start(userId, brief, design, GymProgress::forARunJob);
    }
}
