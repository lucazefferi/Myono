package app.koraei.service;

import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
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
 * <p>If anything goes wrong — no provider, budget exhausted, the call itself fails — the caller
 * gets an explanatory key and the workout keeps working without a comment. Nothing here throws.
 */
@Service
public class GymCoachService {

    private static final Logger log = LoggerFactory.getLogger(GymCoachService.class);

    private final CoachClient coach;
    private final AiBudgetGuard budget;
    private final AiMetrics metrics;
    private final CoachReplyRenderer renderer;
    private final GymCoachPrompt prompt;
    private final UserService users;

    public GymCoachService(
            CoachClient coach,
            AiBudgetGuard budget,
            AiMetrics metrics,
            CoachReplyRenderer renderer,
            GymCoachPrompt prompt,
            UserService users) {
        this.coach = coach;
        this.budget = budget;
        this.metrics = metrics;
        this.renderer = renderer;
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
        return ask(userId, "gym-feedback", prompt.exerciseContext(exercise));
    }

    /** Analyses the whole session at "Termina Allenamento": every exercise, once. */
    public GymCoachReply sessionSummary(UUID userId, WorkoutSession session) {
        return ask(userId, "gym-summary", prompt.sessionContext(session));
    }

    private GymCoachReply ask(UUID userId, String feature, String context) {
        AiBudgetGuard.Refusal refusal = budget.checkAllowance(userId);
        if (refusal != null) {
            return GymCoachReply.unavailable(messageKeyFor(refusal));
        }

        ChatClient client = coach.get().orElse(null);
        if (client == null) {
            log.debug("Gym coach feedback requested but no AI provider is configured");
            return GymCoachReply.unavailable("gym.error.unavailable");
        }

        if (!budget.tryAcquireCallSlot()) {
            return GymCoachReply.unavailable("gym.error.busy");
        }
        budget.recordCall(userId, feature);
        long start = System.currentTimeMillis();
        try {
            var language = users.getProfile(userId).preferredLanguage();
            ChatResponse response = client.prompt()
                    .system(prompt.systemPrompt(language))
                    .user(context)
                    .call()
                    .chatResponse();

            String answer = response.getResult().getOutput().getText();
            var usage = response.getMetadata() == null ? null : response.getMetadata().getUsage();
            metrics.recordChat(System.currentTimeMillis() - start, true,
                    usage == null ? null : usage.getPromptTokens(),
                    usage == null ? null : usage.getCompletionTokens());

            return GymCoachReply.answered(renderer.toSafeHtml(answer));

        } catch (RuntimeException e) {
            log.warn("Gym coach reply failed for user {}: {}", userId, e.toString());
            metrics.recordChat(System.currentTimeMillis() - start, false, null, null);
            return GymCoachReply.unavailable("gym.error.providerDown");
        } finally {
            budget.releaseCallSlot();
        }
    }

    private String messageKeyFor(AiBudgetGuard.Refusal refusal) {
        return switch (refusal) {
            case TOO_FAST -> "gym.error.tooFast";
            case DAILY_CAP_REACHED -> "gym.error.dailyCap";
            case SYSTEM_BUSY -> "gym.error.busy";
        };
    }
}
