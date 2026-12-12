package app.myono.service;

import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import app.myono.config.ImportExecutorConfig;
import app.myono.dto.GymBrief;
import app.myono.dto.GymDraft;

/**
 * The gym card proposal as a job on the server, which the page polls (05/12, DA-FARE §123; Luca: <i>«se cambio app
 * mettendola in background si ferma»</i>). The job, the language and the expiry are {@link ProposalJobs}.
 */
@Component
public class GymProposals extends ProposalJobs<GymBrief, GymDraft> {

    public GymProposals(@Qualifier(ImportExecutorConfig.GYM_PROPOSAL_EXECUTOR_BEAN) Executor executor) {
        super(executor, GymDraft::problem, "gym");
    }

    /**
     * Starts the athlete's gym proposal, or leaves the one already running.
     *
     * @param brief what the page must get back with the proposal
     */
    public Job<GymBrief, GymDraft> start(UUID userId, GymBrief brief, Supplier<GymDraft> design) {
        return start(userId, brief, design, GymProgress::forAJob);
    }
}
