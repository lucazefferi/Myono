package app.myono.service;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.AthleteProfile;
import app.myono.exception.NotFoundException;
import app.myono.model.CycleStatus;
import app.myono.model.MemorySource;
import app.myono.model.OnboardingStep;
import app.myono.model.UserAccount;
import app.myono.repository.MacroCycleRepository;
import app.myono.repository.UserAccountRepository;
import app.myono.repository.UserDisciplineRepository;
import app.myono.repository.UserGoalRepository;

/**
 * The guided setup: where it opens, which questions it will not walk past, and when it is over.
 *
 * <p><b>What has been answered is read, never stored</b>: from the profile, the disciplines, the goals and the notes, where
 * the application actually keeps it. Two things are stored: whether the setup is open ({@code onboarding_done_at}) and, since
 * 28/12, the screen the athlete got to ({@code onboarding_step}), so that who closes the app halfway finds that screen again
 * and not the first question without an answer (a tester: «sarebbe buono se mi riporta all'ultima schermata che avevi
 * lasciato»).
 *
 * <p>The walk is a straight line, the same for everybody: four screens, one after the other, back and forth, each with what
 * was answered in it. A screen already answered is not skipped any more: going back one step and forward again used to jump
 * over questions. Two are required, the body figures and the disciplines; the others carry «Salta», and the last one closes
 * the setup. Nothing outside it opens until then ({@code OnboardingGate}).
 */
@Service
public class OnboardingService {

    private final UserAccountRepository users;
    private final UserDisciplineRepository disciplines;
    private final UserGoalRepository goals;
    private final MemoryService memory;
    private final MacroCycleRepository macroCycles;
    private final Welcome welcome;

    public OnboardingService(UserAccountRepository users, UserDisciplineRepository disciplines,
            UserGoalRepository goals, MemoryService memory, MacroCycleRepository macroCycles, Welcome welcome) {
        this.users = users;
        this.disciplines = disciplines;
        this.goals = goals;
        this.memory = memory;
        this.macroCycles = macroCycles;
        this.welcome = welcome;
    }

    /** Whether the guided setup is still open for this athlete: until then the rest of the application waits. */
    @Transactional(readOnly = true)
    public boolean isOpen(UUID userId) {
        return require(userId).getOnboardingDoneAt() == null;
    }

    /**
     * The screen the setup opens on: the one the athlete got to, else the first without an answer, else the last, whose
     * command closes the setup. A required question left behind comes first in any case.
     */
    @Transactional(readOnly = true)
    public OnboardingStep resumeAt(UUID userId) {
        OnboardingStep wanted = require(userId).getOnboardingStep()
                .orElseGet(() -> Arrays.stream(OnboardingStep.values())
                        .filter(step -> !isAnswered(userId, step)).findFirst()
                        .orElse(OnboardingStep.values()[OnboardingStep.values().length - 1]));
        OnboardingStep gate = gateBefore(userId, wanted);
        return gate == null ? wanted : gate;
    }

    /** The athlete got to this screen: the setup opens here next time. */
    @Transactional
    public void moveTo(UUID userId, OnboardingStep step) {
        require(userId).setOnboardingStep(step);
    }

    /** Whether a question already has its answer, wherever it was given. */
    @Transactional(readOnly = true)
    public boolean isAnswered(UUID userId, OnboardingStep step) {
        return switch (step) {
            case BODY -> hasEssentials(userId);
            case SPORTS -> !disciplines.findFor(userId).isEmpty();
            case GOALS -> !goals.findFor(userId).isEmpty();
            // Something the athlete said about themselves: what is typed here is read for durable facts and kept as a
            // SELF_REPORT (03/10), or a CHAT_NOTE from before. The goals sentence and the habits are the application's.
            case NOTES -> memory.listAll(userId).stream()
                    .anyMatch(note -> note.source() == MemorySource.SELF_REPORT
                            || note.source() == MemorySource.CHAT_NOTE);
        };
    }

    /**
     * The four figures the setup will not walk past: birth date, weight, height, sex. Not the lifestyle: a gate standing on
     * an optional field is a gate an athlete cannot open. Read by the gate and by the controller that refuses the form
     * without them.
     */
    @Transactional(readOnly = true)
    public boolean hasEssentials(UUID userId) {
        AthleteProfile profile = AthleteProfile.from(require(userId));
        return profile.birthDate() != null
                && profile.weightKg() != null
                && profile.heightCm() != null
                && profile.sex() != null;
    }

    /**
     * The required question still unanswered before the one being asked for, or null: a typed address, a stale tab or a
     * bookmark goes back to it.
     */
    @Transactional(readOnly = true)
    public OnboardingStep gateBefore(UUID userId, OnboardingStep wanted) {
        return firstMissingRequired(userId).filter(missing -> missing.ordinal() < wanted.ordinal()).orElse(null);
    }

    /** The first required question this athlete has not answered, or empty. */
    @Transactional(readOnly = true)
    public Optional<OnboardingStep> firstMissingRequired(UUID userId) {
        return Arrays.stream(OnboardingStep.values())
                .filter(OnboardingStep::required)
                .filter(step -> !isAnswered(userId, step))
                .findFirst();
    }

    /** Every screen with its state, for the progress bars. */
    @Transactional(readOnly = true)
    public List<StepState> progress(UUID userId, OnboardingStep current) {
        return Arrays.stream(OnboardingStep.values())
                .map(step -> StepState.on(step, current, isAnswered(userId, step)))
                .toList();
    }

    /**
     * Closes the setup, from its last screen: false while a required question is open (a stale page, a request written by
     * hand). The first Home then asks for the phone's consents and guides to the first plan ({@code UserAccount.homeAsk});
     * the «Da dove cominci?» card, which asks the same thing, does not show. Closing twice does not move the date.
     */
    @Transactional
    public boolean close(UUID userId) {
        if (firstMissingRequired(userId).isPresent()) {
            return false;
        }
        UserAccount account = require(userId);
        if (account.getOnboardingDoneAt() == null) {
            account.finishOnboarding(macroCycles.countByUserIdAndStatus(userId, CycleStatus.ACTIVE) > 0);
            welcome.done(userId);
        }
        return true;
    }

    private UserAccount require(UUID userId) {
        return users.findById(userId).orElseThrow(() -> new NotFoundException("User not found"));
    }

    /**
     * One bar of the progress indicator.
     *
     * @param answered the account holds an answer to it
     * @param current  the screen being looked at
     * @param skipped  before the screen being looked at, and without an answer: the bars say it apart from «still to come»
     */
    public record StepState(OnboardingStep step, boolean answered, boolean current, boolean skipped) {

        /** A step as the walk to {@code current} sees it: the one place the rule of «skipped» is written. */
        public static StepState on(OnboardingStep step, OnboardingStep current, boolean answered) {
            return new StepState(step, answered, step == current, !answered && step.ordinal() < current.ordinal());
        }
    }
}
