package app.koraei.service;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.koraei.dto.AthleteProfile;
import app.koraei.exception.NotFoundException;
import app.koraei.model.OnboardingStep;
import app.koraei.model.UserAccount;
import app.koraei.repository.UserAccountRepository;
import app.koraei.repository.UserDisciplineRepository;
import app.koraei.repository.UserGoalRepository;

/**
 * The guided setup: which question comes next, and when to stop asking.
 *
 * <p><b>The step is derived, never stored.</b> A stored cursor is the obvious design and it drifts: the
 * athlete can fill their profile from /profile, declare disciplines from /goals or connect Strava from
 * the dashboard, and a wizard that remembered "you are on step 2" would then ask for a weight it
 * already has. Reading the account each time costs three small queries on a page nobody opens twice,
 * and it can never be wrong.
 *
 * <p>The only thing stored is whether the setup is open at all — {@code onboarding_done_at}, null while
 * it is. Finishing and dismissing write the same timestamp on purpose: both mean "do not put this in
 * front of me again", and the difference between them is not something the application should act on.
 * What is still missing keeps being said by the setup banners, which is their job.
 *
 * <p>Nothing here is mandatory. A first-run wizard that will not let go is where people close the tab,
 * and every question has a "later" on it. The cost of skipping is stated on the screen that asks, in
 * the terms it costs: without a weight there are no calories, without a target there are no
 * percentages.
 */
@Service
public class OnboardingService {

    private final UserAccountRepository users;
    private final UserDisciplineRepository disciplines;
    private final UserGoalRepository goals;
    private final TrainingHistoryService history;

    public OnboardingService(UserAccountRepository users, UserDisciplineRepository disciplines,
            UserGoalRepository goals, TrainingHistoryService history) {
        this.users = users;
        this.disciplines = disciplines;
        this.goals = goals;
        this.history = history;
    }

    /** Whether the guided setup is still open for this athlete. */
    @Transactional(readOnly = true)
    public boolean isOpen(UUID userId) {
        return require(userId).getOnboardingDoneAt() == null;
    }

    /**
     * The first step that still has something to ask, or {@link OnboardingStep#DONE}.
     *
     * <p>Called with the step the athlete has just finished, so the answer is always <em>forwards</em>:
     * a weight typed into step BODY leaves that step complete and the next unanswered one is SPORTS.
     * Passing WELCOME asks "where should this athlete start", which is the same question.
     *
     * <p>Steps already satisfied are skipped rather than shown empty. Somebody who declared their
     * disciplines from /goals last week and only now opens the setup is not asked to do it again.
     */
    @Transactional(readOnly = true)
    public OnboardingStep nextAfter(UUID userId, OnboardingStep current) {
        OnboardingStep[] all = OnboardingStep.values();
        for (int i = current.ordinal() + 1; i < all.length; i++) {
            if (all[i] == OnboardingStep.DONE || !isSatisfied(userId, all[i])) {
                return all[i];
            }
        }
        return OnboardingStep.DONE;
    }

    /**
     * Whether a step's question has already been answered.
     *
     * <p>Each answer is read where the application actually keeps it — the profile's own completeness
     * rule, the disciplines table, the goals table, the training history — rather than from a flag the
     * wizard set. That is what makes the setup agree with the rest of the application instead of
     * having an opinion of its own.
     */
    @Transactional(readOnly = true)
    public boolean isSatisfied(UUID userId, OnboardingStep step) {
        return switch (step) {
            // The same rule the setup banner uses: weight, height, sex, lifestyle, and a heart rate
            // it can either read or derive. One definition of "this profile can support an estimate".
            case BODY -> !AthleteProfile.from(require(userId)).isIncomplete();
            case SPORTS -> !disciplines.findFor(userId).isEmpty();
            case GOALS -> !goals.findFor(userId).isEmpty();
            // Any workout at all, from any source: an imported file, a connected account, or a gym
            // session logged by hand. The question this step asks is "where will the data come from",
            // and one workout in the account answers it whichever way it arrived.
            case DATA -> history.count(userId) > 0;
            case WELCOME, DONE -> true;
        };
    }

    /** Every step with its state, for the progress indicator. */
    @Transactional(readOnly = true)
    public List<StepState> progress(UUID userId, OnboardingStep current) {
        return java.util.Arrays.stream(OnboardingStep.values())
                .filter(OnboardingStep::asksSomething)
                .map(step -> new StepState(step, isSatisfied(userId, step), step == current))
                .toList();
    }

    /**
     * Closes the guided setup, whether it was finished or waved away.
     *
     * <p>Idempotent, and deliberately so: the last screen and the "later" link both land here, and an
     * athlete who presses the browser's back button and finishes again should not have the date moved.
     */
    @Transactional
    public void close(UUID userId) {
        UserAccount account = require(userId);
        if (account.getOnboardingDoneAt() == null) {
            account.markOnboardingDone();
        }
    }

    /**
     * Opens it again, for an athlete who asks to be walked through a second time.
     *
     * <p>Not reachable from the interface today. It exists because "close" is otherwise a one-way door
     * on an account, and because support answering "can I redo the setup?" with "no" would be a silly
     * answer to a reasonable question.
     */
    @Transactional
    public void reopen(UUID userId) {
        require(userId).reopenOnboarding();
    }

    private UserAccount require(UUID userId) {
        return users.findById(userId).orElseThrow(() -> new NotFoundException("User not found"));
    }

    /**
     * One dot in the progress indicator.
     *
     * @param step      which question
     * @param satisfied whether the account already holds an answer to it
     * @param current   whether this is the screen being looked at
     */
    public record StepState(OnboardingStep step, boolean satisfied, boolean current) {
    }
}
