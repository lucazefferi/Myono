package app.koraei.service;

import java.util.UUID;

import org.springframework.stereotype.Service;

import app.koraei.dto.GymCoachReply;
import app.koraei.model.WorkoutExerciseLog;
import app.koraei.model.WorkoutSession;

/**
 * The gym coach's two comments: one exercise's deviations, and a whole session's.
 *
 * <p>A separate service from {@link ChatService} rather than a mode of it, because there is no
 * conversation here to append to and no thread to store — each comment is generated once, cached
 * on the exercise or session it is about, and never replayed as history to a later call. What it
 * shares with the chat is everything that keeps a call to an external provider safe: the same
 * {@link AiBudgetGuard} ledger, the same concurrency limit, and the same sanitising step before
 * anything reaches a page (spec §7.8, §9.9, §9.10).
 *
 * <p>The prompt context can be prepared separately from the provider call. That split is deliberate:
 * callers that own a database transaction build an immutable {@link String} snapshot while their
 * entities are attached, commit, and only then call the external provider. A slow model therefore
 * never holds a database connection open just to keep a JPA entity readable.
 *
 * <p>If anything goes wrong — no provider, budget exhausted, the call itself fails — the caller
 * gets an explanatory key and the workout keeps working without a comment. Nothing here throws.
 */
@Service
public class GymCoachService {

    private final OneShotCoach oneShot;
    private final GymCoachPrompt prompt;
    private final UserService users;

    public GymCoachService(OneShotCoach oneShot, GymCoachPrompt prompt, UserService users) {
        this.oneShot = oneShot;
        this.prompt = prompt;
        this.users = users;
    }

    /**
     * Comments on one exercise's deviations from its plan.
     *
     * <p>Refuses to spend a call when there is nothing to comment on: the tracker only offers this
     * button once a set has actually been logged differently from the template, and the service
     * guards the same rule rather than trusting the caller to have checked it.
     */
    public GymCoachReply exerciseFeedback(UUID userId, WorkoutExerciseLog exercise) {
        if (!exercise.hasDeviation()) {
            return GymCoachReply.unavailable("gym.error.noDeviation");
        }
        return exerciseFeedback(userId, exerciseContext(exercise));
    }

    /** Executes a previously snapshotted exercise request, with no JPA entity kept alive. */
    public GymCoachReply exerciseFeedback(UUID userId, String context) {
        return ask(userId, "gym-feedback", context);
    }

    /** Analyses the whole session at "Termina Allenamento": every exercise, once. */
    public GymCoachReply sessionSummary(UUID userId, WorkoutSession session) {
        return sessionSummary(userId, sessionContext(session));
    }

    /** Executes a previously snapshotted session request, with no JPA entity kept alive. */
    public GymCoachReply sessionSummary(UUID userId, String context) {
        return ask(userId, "gym-summary", context);
    }

    /** Pure snapshot used inside a short transaction before an exercise AI call. */
    String exerciseContext(WorkoutExerciseLog exercise) {
        return prompt.exerciseContext(exercise);
    }

    /** Pure snapshot used inside a short transaction before a session AI call. */
    String sessionContext(WorkoutSession session) {
        return prompt.sessionContext(session);
    }

    /**
     * The shared one-shot call, with the gym's own system prompt and its own error wording.
     *
     * <p>The budget check, the ledger entry, the concurrency slot, the metrics and the sanitising
     * used to be written out here. They are in {@link OneShotCoach} now, because the dashboard's
     * box comments need exactly the same forty lines and two copies of that is two places to get a
     * released slot or an unsanitised reply wrong.
     */
    private GymCoachReply ask(UUID userId, String feature, String context) {
        var language = users.getProfile(userId).preferredLanguage();
        return oneShot.ask(userId, feature, prompt.systemPrompt(language), context, ERRORS);
    }

    private static final OneShotCoach.ErrorKeys ERRORS = OneShotCoach.ErrorKeys.under("gym.error");
}
