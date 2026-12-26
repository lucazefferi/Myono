package app.myono.service;

import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.repository.PlanOutcomeRepository;

/**
 * The outcome of a plan, written when the plan ends (26/12, DA-FARE §134 A): its sessions done on the total, the load of the
 * workouts that did them, the race against the target, the tests from before the start to the end, the pains and the
 * injuries. Until then a closed plan kept only its sessions, and a deleted one not even those: the done ones lost the link,
 * and the race and the tests no longer said which preparation they came from.
 *
 * <p><b>Two moments, one count.</b> The night writes every finished or left plan without an outcome, for every athlete, in
 * one statement: a plan is closed in five places (its race passed, «Chiudi», «Sostituisci», a new block, a plan of schedules
 * that stopped), and a new place is covered by itself. A deletion cannot wait for the night, because the plan's rows go
 * with it: whoever deletes a plan calls {@link #beforeDeleting} first, before any of its dates go too.
 *
 * <p>It is the athlete's history, written for everybody. The analyses of the team read it only for athletes whose research
 * consent is on ({@code users.research_consent_at}), and the coach never reads it: no other athlete's number reaches a prompt.
 */
@Service
public class PlanOutcomes {

    private static final Logger log = LoggerFactory.getLogger(PlanOutcomes.class);

    private final PlanOutcomeRepository outcomes;
    private final AthleteClock clock;

    public PlanOutcomes(PlanOutcomeRepository outcomes, AthleteClock clock) {
        this.outcomes = outcomes;
        this.clock = clock;
    }

    /**
     * Every night at 03:40 Rome, after the plans of schedules that stopped are closed (03:10) and before the passed pains are
     * purged (03:47): the outcomes of the plans closed since.
     */
    @Scheduled(cron = "${app.plan.outcomes-cron:0 40 3 * * *}", zone = "Europe/Rome")
    @Transactional
    public int writeTheEnded() {
        int written = outcomes.writeTheEnded(PlanTests.STILL_FRESH_DAYS);
        if (written > 0) {
            log.info("Plan outcomes written: {}", written);
        }
        return written;
    }

    /** Before a plan of this athlete is deleted: its outcome, as it stands today. Nothing if the plan is not theirs. */
    @Transactional
    public void beforeDeleting(UUID userId, UUID planId) {
        outcomes.writeBeforeDeleting(userId, planId, clock.now(userId).today(), PlanTests.STILL_FRESH_DAYS);
    }
}
