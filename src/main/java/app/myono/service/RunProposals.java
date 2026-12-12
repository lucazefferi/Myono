package app.myono.service;

import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import app.myono.config.ImportExecutorConfig;
import app.myono.dto.RunBrief;
import app.myono.dto.RunDraft;

/**
 * The run and trail card proposal as a job on the server, which the page polls (12/12): the same waiting screen and bar as
 * the gym's ({@link ProposalJobs}), on the same executor.
 */
@Component
public class RunProposals extends ProposalJobs<RunBrief, RunDraft> {

    public RunProposals(@Qualifier(ImportExecutorConfig.GYM_PROPOSAL_EXECUTOR_BEAN) Executor executor) {
        super(executor, RunDraft::problem, "run");
    }

    /** Starts the athlete's run card proposal, or leaves the one already running. */
    public Job<RunBrief, RunDraft> start(UUID userId, RunBrief brief, Supplier<RunDraft> design) {
        return start(userId, brief, design, GymProgress::forARunJob);
    }
}
