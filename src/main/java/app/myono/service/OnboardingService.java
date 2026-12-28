package app.myono.service;

import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.AthleteProfile;
import app.myono.exception.NotFoundException;
import app.myono.model.CycleStatus;
import app.myono.model.OnboardingStep;
import app.myono.model.UserAccount;
import app.myono.repository.MacroCycleRepository;
import app.myono.repository.UserAccountRepository;
import app.myono.repository.UserDisciplineRepository;

/**
 * The guided setup: where it opens, which question it will not walk past, and when it is over.
 *
 * <p><b>What has been answered is read, never stored</b>: from the profile and the disciplines, where the application keeps
 * it. Only the end of the setup is stored ({@code onboarding_done_at}). Both screens are required, so the first one without an
 * answer is also where who closed the app halfway finds the setup open again. Nothing outside it opens until then
 * ({@code OnboardingGate}).
 */
@Service
public class OnboardingService {

    private final UserAccountRepository users;
    private final UserDisciplineRepository disciplines;
    private final MacroCycleRepository macroCycles;
    private final Welcome welcome;

    public OnboardingService(UserAccountRepository users, UserDisciplineRepository disciplines,
            MacroCycleRepository macroCycles, Welcome welcome) {
        this.users = users;
        this.disciplines = disciplines;
        this.macroCycles = macroCycles;
        this.welcome = welcome;
    }

    /** Whether the guided setup is still open for this athlete: until then the rest of the application waits. */
    @Transactional(readOnly = true)
    public boolean isOpen(UUID userId) {
        return require(userId).getOnboardingDoneAt() == null;
    }

    /** The screen the setup opens on: the first without an answer, else the last, whose command closes the setup. */
    @Transactional(readOnly = true)
    public OnboardingStep resumeAt(UUID userId) {
        return firstMissing(userId).orElse(OnboardingStep.values()[OnboardingStep.values().length - 1]);
    }

    /** Whether a question already has its answer, wherever it was given. */
    @Transactional(readOnly = true)
    public boolean isAnswered(UUID userId, OnboardingStep step) {
        return switch (step) {
            case BODY -> hasEssentials(userId);
            case SPORTS -> !disciplines.findFor(userId).isEmpty();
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
     * The question still unanswered before the one being asked for, or null: a typed address, a stale tab or a bookmark goes
     * back to it.
     */
    @Transactional(readOnly = true)
    public OnboardingStep gateBefore(UUID userId, OnboardingStep wanted) {
        return firstMissing(userId).filter(missing -> missing.ordinal() < wanted.ordinal()).orElse(null);
    }

    private Optional<OnboardingStep> firstMissing(UUID userId) {
        return Arrays.stream(OnboardingStep.values()).filter(step -> !isAnswered(userId, step)).findFirst();
    }

    /**
     * Closes the setup, from its last screen: false while a question is open (a stale page, a request written by
     * hand). The first Home then asks for the phone's consents and guides to the first plan ({@code UserAccount.homeAsk});
     * the «Da dove cominci?» card, which asks the same thing, does not show. Closing twice does not move the date.
     */
    @Transactional
    public boolean close(UUID userId) {
        if (firstMissing(userId).isPresent()) {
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
}
